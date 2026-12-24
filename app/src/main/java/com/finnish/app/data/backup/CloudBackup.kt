package com.finnish.app.data.backup

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.finnish.app.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * v0.37.0 Cloud backup: the same zip as [BackupFile], stored in the user's own Firestore space
 * (users/{uid}/backup/meta + users/{uid}/backup/part{i}, 700 KB parts so any size fits under Firestore's 1 MiB doc limit).
 * Sign-in is Google via Credential Manager -> Firebase Auth. Rules allow only the owner (users/{uid}/...).
 */
object CloudBackup {
    private const val PART = 700_000
    private const val PREFS = "cloud_backup"
    private const val KEY_LAST = "last"
    private const val KEY_AUTO = "auto"

    val user get() = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val email: String? get() = user?.email

    /** v0.38.0: what the account UI shows; updated by every call below. */
    data class Ui(val email: String?, val name: String?, val last: Long, val busy: Busy = Busy.None)
    enum class Busy { None, SigningIn, BackingUp, Restoring }

    var ui by androidx.compose.runtime.mutableStateOf(Ui(null, null, 0L))
        private set

    fun refresh(context: Context) {
        val u = user
        ui = ui.copy(email = u?.email, name = u?.displayName?.takeIf { it.isNotBlank() }, last = lastBackupMillis(context))
    }

    fun autoEnabled(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AUTO, true)
    fun setAuto(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO, on).apply()

    private suspend fun <T> busy(context: Context, b: Busy, block: suspend () -> T): T {
        ui = ui.copy(busy = b)
        try { return block() } finally { refresh(context); ui = ui.copy(busy = Busy.None) }
    }

    fun lastBackupMillis(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST, 0L)

    /** Shows the Google account sheet (needs an Activity context). */
    suspend fun signIn(activityContext: Context) = busy(activityContext.applicationContext, Busy.SigningIn) { signInInner(activityContext) }

    private suspend fun signInInner(activityContext: Context) {
        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(activityContext.getString(R.string.default_web_client_id))
            .setAutoSelectEnabled(false)
            .build()
        val result = CredentialManager.create(activityContext)
            .getCredential(activityContext, GetCredentialRequest.Builder().addCredentialOption(option).build())
        val cred = result.credential
        require(cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "Not a Google account" }
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
    }

    suspend fun signOut(context: Context) {
        FirebaseAuth.getInstance().signOut()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_LAST).apply()
        runCatching { CredentialManager.create(context).clearCredentialState(androidx.credentials.ClearCredentialStateRequest()) }
        refresh(context)
    }

    private fun dir(uid: String) = FirebaseFirestore.getInstance().collection("users").document(uid).collection("backup")

    suspend fun backUp(context: Context) = busy(context, Busy.BackingUp) { backUpInner(context) }

    private suspend fun backUpInner(context: Context) {
        val uid = user?.uid ?: error("Not signed in")
        val bytes = BackupFile.exportBytes(context)
        val parts = (bytes.size + PART - 1) / PART
        val d = dir(uid)
        for (i in 0 until parts) {
            val chunk = bytes.copyOfRange(i * PART, minOf(bytes.size, (i + 1) * PART))
            d.document("part$i").set(mapOf("data" to Blob.fromBytes(chunk))).await()
        }
        d.document("meta").set(mapOf("parts" to parts, "size" to bytes.size, "at" to Timestamp.now(), "app" to context.packageName)).await()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
    }

    /** When the cloud copy was made, or null if there is none. */
    suspend fun cloudBackupAt(): Long? {
        val uid = user?.uid ?: return null
        val meta = dir(uid).document("meta").get().await()
        return meta.getTimestamp("at")?.toDate()?.time
    }

    suspend fun restore(context: Context): Boolean = busy(context, Busy.Restoring) { restoreInner(context) }

    private suspend fun restoreInner(context: Context): Boolean {
        val uid = user?.uid ?: return false
        val d = dir(uid)
        val meta = d.document("meta").get().await()
        val parts = (meta.getLong("parts") ?: return false).toInt()
        val out = java.io.ByteArrayOutputStream()
        for (i in 0 until parts) {
            val blob = d.document("part$i").get().await().getBlob("data") ?: return false
            out.write(blob.toBytes())
        }
        return BackupFile.restoreBytes(context, out.toByteArray())
    }

    /** Called when the app opens: a quiet backup at most every 12 hours while signed in. */
    suspend fun autoBackUp(context: Context) {
        if (user == null || !autoEnabled(context)) return
        if (System.currentTimeMillis() - lastBackupMillis(context) < 12 * 3_600_000L) return
        runCatching { backUp(context) }
    }
}
