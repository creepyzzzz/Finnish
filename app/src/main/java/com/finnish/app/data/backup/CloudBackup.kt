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

/**
 * v0.37.0 Cloud backup: the same zip as [BackupFile], stored in the user's own Firestore space
 * (users/{uid}/backup/meta + users/{uid}/backup/part{i}, 700 KB parts so any size fits under Firestore's 1 MiB doc limit).
 * Sign-in is Google via Credential Manager -> Firebase Auth. Rules allow only the owner (users/{uid}/...).
 */
object CloudBackup {
    private const val PART = 700_000
    private const val PREFS = "cloud_backup"
    private const val KEY_LAST = "last"

    val user get() = FirebaseAuth.getInstance().currentUser
    val email: String? get() = user?.email

    fun lastBackupMillis(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST, 0L)

    /** Shows the Google account sheet (needs an Activity context). */
    suspend fun signIn(activityContext: Context) {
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

    fun signOut() = FirebaseAuth.getInstance().signOut()

    private fun dir(uid: String) = FirebaseFirestore.getInstance().collection("users").document(uid).collection("backup")

    suspend fun backUp(context: Context) {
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

    suspend fun restore(context: Context): Boolean {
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
        if (user == null) return
        if (System.currentTimeMillis() - lastBackupMillis(context) < 12 * 3_600_000L) return
        runCatching { backUp(context) }
    }
}
