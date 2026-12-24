package com.basharat.neet.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.basharat.neet.AppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * v0.35.0 Backup to a file: one zip with the Room database (neet.db, checkpointed so it is one self-contained file)
 * and the settings DataStore. Restore replaces both and restarts the app. File names do not depend on the package,
 * so a backup from the old app ID restores into the renamed app (com.finnish.app).
 */
object BackupFile {
    private const val DB = "neet.db"
    private const val PREFS = "settings.preferences_pb"
    private const val MARK = "finnish-backup.txt"

    private fun prefsFile(c: Context) = File(c.filesDir, "datastore/$PREFS")

    suspend fun export(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val graph = AppGraph.get(app)
        runCatching { graph.settings.update { graph.settingsController.current } }
        graph.db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        val db = app.getDatabasePath(DB)
        app.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry(MARK))
                zip.write("Finnish backup\nversion=1\ncreated=${System.currentTimeMillis()}\n".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(DB))
                db.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                val p = prefsFile(app)
                if (p.exists()) {
                    zip.putNextEntry(ZipEntry(PREFS))
                    p.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    /** Reads the backup into temp files first; nothing is replaced unless it holds a real Finnish database. */
    suspend fun restore(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val tmp = File(app.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        var marked = false
        app.contentResolver.openInputStream(uri)!!.use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    when (e.name) {
                        MARK -> marked = true
                        DB, PREFS -> File(tmp, e.name).outputStream().use { zip.copyTo(it) }
                    }
                }
            }
        }
        val newDb = File(tmp, DB)
        val header = if (newDb.length() > 16) newDb.inputStream().use { s -> ByteArray(15).also { s.read(it) } } else ByteArray(0)
        if (!marked || String(header) != "SQLite format 3") { tmp.deleteRecursively(); return@withContext false }
        runCatching { AppGraph.get(app).db.close() }
        val db = app.getDatabasePath(DB)
        File(db.path + "-wal").delete()
        File(db.path + "-shm").delete()
        newDb.copyTo(db, overwrite = true)
        File(tmp, PREFS).takeIf { it.exists() }?.let { it.copyTo(prefsFile(app).apply { parentFile?.mkdirs() }, overwrite = true) }
        tmp.deleteRecursively()
        true
    }

    /** Fresh process so Room and DataStore open the restored files. */
    fun restart(context: Context) {
        val app = context.applicationContext
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            app.startActivity(Intent.makeRestartActivityTask(it.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}
