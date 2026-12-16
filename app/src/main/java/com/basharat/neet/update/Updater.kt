package com.basharat.neet.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.basharat.neet.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * In-app updater (v0.18.0): GitHub Releases of the public repo [Repo], no auth.
 *
 * check -> Offer (sheet) -> download into cache (resumable `.part`) -> verify (same package, newer versionCode,
 * same signing cert SHA-256 as the running app) -> "install unknown apps" allowed? (else explain + open the system
 * page, continue on return) -> PackageInstaller session -> [InstallReceiver] shows the system confirm.
 * Offline, rate limits and "no releases" are quiet on the automatic check; the manual check says one plain line.
 */
class Updater(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("updater", Context.MODE_PRIVATE)
    private var job: Job? = null

    /** What the update sheet and the Settings row show. Compose state, read on the main thread. */
    var phase: UpdatePhase by mutableStateOf(UpdatePhase.Idle)
        private set

    /** The sheet is wanted on screen (the host shows / hides the Mochi sheet from this). */
    var sheetWanted: Boolean by mutableStateOf(false)
        private set

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** App start: at most once per 12 h, only with Auto-check on. Never shows anything unless there is an update. */
    fun checkOnStart(autoCheck: Boolean) {
        if (!autoCheck) return
        val last = prefs.getLong(KeyLastCheck, 0L)
        if (System.currentTimeMillis() - last in 0 until CheckEveryMs) return
        check(manual = false)
    }

    /** Settings > Check for updates (manual = always runs, says what happened). */
    fun check(manual: Boolean) {
        if (phase is UpdatePhase.Checking || phase is UpdatePhase.Downloading || phase is UpdatePhase.Installing) {
            if (manual && phase !is UpdatePhase.Checking) sheetWanted = true
            return
        }
        // An update already found: the row reopens its sheet.
        val shown = phase
        if (manual && (shown is UpdatePhase.Offer || shown is UpdatePhase.NeedsPermission)) { sheetWanted = true; return }
        phase = UpdatePhase.Checking
        job = scope.launch {
            val result = withContext(Dispatchers.IO) { fetchLatest() }
            when (result) {
                is Fetch.Ok -> {
                    prefs.edit().putLong(KeyLastCheck, System.currentTimeMillis()).apply()
                    val rel = result.release
                    if (rel != null && isNewer(rel.version, currentVersion)) {
                        phase = UpdatePhase.Offer(rel)
                        sheetWanted = true
                    } else {
                        withContext(Dispatchers.IO) { clearCache() }
                        phase = if (manual) UpdatePhase.UpToDate else UpdatePhase.Idle
                    }
                }
                is Fetch.Failed -> {
                    if (result.reachedServer) prefs.edit().putLong(KeyLastCheck, System.currentTimeMillis()).apply()
                    phase = if (manual) UpdatePhase.CheckFailed(result.message) else UpdatePhase.Idle
                }
            }
        }
    }

    /** Sheet "Later" / dragged away. A running download keeps going; when it is ready the installer opens. */
    fun dismiss() {
        sheetWanted = false
        val p = phase
        if (p is UpdatePhase.Failed) phase = UpdatePhase.Offer(p.release)
    }

    fun cancelDownload() {
        val p = phase
        job?.cancel()
        if (p is UpdatePhase.Downloading) phase = UpdatePhase.Offer(p.release)
    }

    /** Sheet "Update" (or "Try again"). */
    fun start(release: Release) {
        job?.cancel()
        job = scope.launch {
            phase = UpdatePhase.Downloading(release, 0L, release.size)
            val file = try {
                withContext(Dispatchers.IO) { download(release) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                phase = UpdatePhase.Failed(release, "The download stopped. Check your internet and try again.")
                sheetWanted = true
                return@launch
            }
            phase = UpdatePhase.Installing(release, verifying = true)
            val problem = withContext(Dispatchers.IO) { verify(file) }
            if (problem != null) {
                file.delete()
                phase = UpdatePhase.Failed(release, problem)
                sheetWanted = true
                return@launch
            }
            installOrAsk(release, file)
        }
    }

    /** "Install unknown apps" off: the sheet explains and opens the system page; [onResume] continues. */
    fun openInstallPermission() {
        val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    /** The app came back to the front: if it was waiting for the permission and it is now on, install. */
    fun onResume() {
        val p = phase
        if (p is UpdatePhase.NeedsPermission && canInstall()) installOrAsk(p.release, p.file)
    }

    private fun installOrAsk(release: Release, file: File) {
        if (!canInstall()) {
            phase = UpdatePhase.NeedsPermission(release, file)
            sheetWanted = true
            return
        }
        phase = UpdatePhase.Installing(release, verifying = false)
        scope.launch {
            val error = withContext(Dispatchers.IO) { runCatching { commitSession(file) }.exceptionOrNull() }
            if (error != null) {
                phase = UpdatePhase.Failed(release, "The installer couldn't start. Try again.")
                sheetWanted = true
            }
        }
    }

    /** From [InstallReceiver]: the install failed or was cancelled in the system dialog. */
    internal fun onInstallFinished(status: Int, message: String?) {
        val release = when (val p = phase) {
            is UpdatePhase.Installing -> p.release
            is UpdatePhase.NeedsPermission -> p.release
            else -> null
        } ?: return
        phase = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdatePhase.Offer(release)
            PackageInstaller.STATUS_FAILURE_STORAGE -> UpdatePhase.Failed(release, "Not enough free space on the phone to install it.")
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                UpdatePhase.Failed(release, "Android wouldn't install this version over the one you have.")
            else -> UpdatePhase.Failed(release, "The update didn't install. Try again.")
        }
        if (status != PackageInstaller.STATUS_FAILURE_ABORTED) sheetWanted = true
    }

    private fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    // ---- network ----------------------------------------------------------------------------------------------

    private sealed interface Fetch {
        data class Ok(val release: Release?) : Fetch
        data class Failed(val message: String, val reachedServer: Boolean) : Fetch
    }

    private fun fetchLatest(): Fetch {
        val conn = try {
            (URL(LatestUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "Finnish/${BuildConfig.VERSION_NAME} (Android)")
            }
        } catch (e: IOException) {
            return Fetch.Failed(Offline, reachedServer = false)
        }
        return try {
            when (val code = conn.responseCode) {
                200 -> Fetch.Ok(parseRelease(conn.inputStream.bufferedReader().use { it.readText() }))
                404 -> Fetch.Ok(null) // no releases yet (or the repo is still private): nothing to offer
                403, 429 -> Fetch.Failed("GitHub is busy right now. Try again in a while.", reachedServer = true)
                else -> Fetch.Failed("Couldn't check right now (error $code).", reachedServer = true)
            }
        } catch (e: IOException) {
            Fetch.Failed(Offline, reachedServer = false)
        } catch (e: org.json.JSONException) {
            Fetch.Failed("Couldn't read the release from GitHub.", reachedServer = true)
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads (or resumes) the asset into the cache. Returns the finished file. */
    private suspend fun download(release: Release): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Only this release's files stay.
        dir.listFiles()?.forEach { if (!it.name.startsWith("finnish-${release.tag}.apk")) it.delete() }
        val done = File(dir, "finnish-${release.tag}.apk")
        if (done.isFile && (release.size <= 0 || done.length() == release.size)) return done
        val part = File(dir, "finnish-${release.tag}.apk.part")
        var url = URL(release.apkUrl)
        var conn: HttpURLConnection
        var redirects = 0
        while (true) {
            val have = if (part.isFile) part.length() else 0L
            conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "Finnish/${BuildConfig.VERSION_NAME} (Android)")
                if (have > 0) setRequestProperty("Range", "bytes=$have-")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location") ?: throw IOException("redirect without location")
                conn.disconnect()
                url = URL(url, loc)
                if (++redirects > 6) throw IOException("too many redirects")
                continue
            }
            if (code == 416) { // the part is already whole (or stale): start over once
                conn.disconnect()
                part.delete()
                if (++redirects > 6) throw IOException("range loop")
                continue
            }
            if (code != 200 && code != 206) { conn.disconnect(); throw IOException("http $code") }
            break
        }
        try {
            val append = conn.responseCode == 206
            if (!append) part.delete()
            var got = if (append) part.length() else 0L
            val total = when {
                release.size > 0 -> release.size
                else -> conn.contentLengthLong.let { if (it > 0) it + got else -1L }
            }
            var lastShown = 0L
            conn.inputStream.use { input ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        got += n
                        val now = System.nanoTime()
                        if (now - lastShown > 80_000_000L) {
                            lastShown = now
                            val shown = got
                            withContext(Dispatchers.Main) { phase = UpdatePhase.Downloading(release, shown, total) }
                        }
                    }
                }
            }
            withContext(Dispatchers.Main) { phase = UpdatePhase.Downloading(release, got, total) }
            if (release.size > 0 && part.length() != release.size) {
                part.delete()
                throw IOException("size mismatch")
            }
        } finally {
            conn.disconnect()
        }
        done.delete()
        if (!part.renameTo(done)) throw IOException("rename failed")
        return done
    }

    // ---- verification -----------------------------------------------------------------------------------------

    /** Null when the file is safe to install: same app, newer, signed with the same certificate. Else a plain reason. */
    private fun verify(file: File): String? {
        val pm = context.packageManager
        val archive = archiveInfo(pm, file) ?: return "The downloaded file isn't a valid app. Nothing was installed."
        if (archive.packageName != context.packageName) return "The downloaded file is a different app. Nothing was installed."
        val installed = installedInfo(pm) ?: return "Couldn't read this app's own signature."
        if (versionCodeOf(archive) <= versionCodeOf(installed)) return "The downloaded version isn't newer than this one."
        val mine = certHashes(installed)
        val theirs = certHashes(archive)
        if (mine.isEmpty() || theirs.isEmpty() || mine != theirs) {
            return "This update isn't signed with Finnish's key, so it was not installed. Your app is unchanged."
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(pm: PackageManager, file: File): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        return if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(file.absolutePath, flags)
        }
    }

    @Suppress("DEPRECATION")
    private fun installedInfo(pm: PackageManager): PackageInfo? = runCatching {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageInfo(context.packageName, flags)
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun versionCodeOf(info: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    /** SHA-256 of each signing certificate of the APK contents (current signers, not the rotation history). */
    @Suppress("DEPRECATION")
    private fun certHashes(info: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val si = info.signingInfo ?: return emptySet()
            // The same call on both sides (installed app and archive), so the sets compare like for like.
            si.apkContentsSigners
        } else {
            info.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { s -> md.digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    // ---- install ----------------------------------------------------------------------------------------------

    private fun commitSession(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite("finnish.apk", 0, file.length()).use { out ->
                    input.copyTo(out, 64 * 1024)
                    session.fsync(out)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(
                context,
                id,
                Intent(context, InstallReceiver::class.java).setPackage(context.packageName),
                flags,
            )
            session.commit(pi.intentSender)
        }
    }

    private fun clearCache() {
        File(context.cacheDir, "updates").deleteRecursively()
    }

    companion object {
        const val Repo = "creepyzzzz/Finnish"
        private const val LatestUrl = "https://api.github.com/repos/$Repo/releases/latest"
        private const val KeyLastCheck = "lastCheck"
        private const val CheckEveryMs = 12L * 60 * 60 * 1000
        private const val Offline = "You're offline. Connect to the internet and try again."

        /** Parses GitHub's release JSON. Null when it has no .apk asset (nothing to install). */
        internal fun parseRelease(json: String): Release? {
            val o = JSONObject(json)
            if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
            val tag = o.optString("tag_name").ifBlank { return null }
            val assets = o.optJSONArray("assets") ?: return null
            var best: JSONObject? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name")
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                if (best == null || name.startsWith("finnish-", ignoreCase = true)) best = a
            }
            val apk = best ?: return null
            return Release(
                tag = tag,
                version = tag.trim().removePrefix("v").removePrefix("V"),
                notes = o.optString("body").takeUnless { it == "null" }.orEmpty().trim(),
                apkUrl = apk.getString("browser_download_url"),
                size = apk.optLong("size", -1L),
                name = o.optString("name").takeUnless { it.isBlank() || it == "null" } ?: tag,
            )
        }

        /** Semver-aware: 0.18.10 > 0.18.9; 1.0.0 > 1.0.0-beta; build metadata ignored; missing parts are 0. */
        fun isNewer(candidate: String, current: String): Boolean = compareVersions(candidate, current) > 0

        fun compareVersions(a: String, b: String): Int {
            fun split(v: String): Pair<List<Int>, String?> {
                val core = v.trim().removePrefix("v").removePrefix("V").substringBefore('+')
                val pre = core.substringAfter('-', "").ifBlank { null }
                val nums = core.substringBefore('-').split('.').map { p -> p.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
                return nums to pre
            }
            val (an, ap) = split(a)
            val (bn, bp) = split(b)
            for (i in 0 until maxOf(an.size, bn.size, 3)) {
                val x = an.getOrElse(i) { 0 }
                val y = bn.getOrElse(i) { 0 }
                if (x != y) return x.compareTo(y)
            }
            return when {
                ap == null && bp == null -> 0
                ap == null -> 1
                bp == null -> -1
                else -> comparePre(ap, bp)
            }
        }

        private fun comparePre(a: String, b: String): Int {
            val x = a.split('.')
            val y = b.split('.')
            for (i in 0 until minOf(x.size, y.size)) {
                val xi = x[i].toIntOrNull()
                val yi = y[i].toIntOrNull()
                val c = when {
                    xi != null && yi != null -> xi.compareTo(yi)
                    xi != null -> -1
                    yi != null -> 1
                    else -> x[i].compareTo(y[i])
                }
                if (c != 0) return c
            }
            return x.size.compareTo(y.size)
        }
    }
}

@Immutable
data class Release(
    val tag: String,
    val version: String,
    val notes: String,
    val apkUrl: String,
    /** Bytes; -1 when GitHub did not say. */
    val size: Long,
    val name: String,
)

sealed interface UpdatePhase {
    data object Idle : UpdatePhase
    data object Checking : UpdatePhase
    data object UpToDate : UpdatePhase
    data class CheckFailed(val message: String) : UpdatePhase
    data class Offer(val release: Release) : UpdatePhase
    data class Downloading(val release: Release, val bytes: Long, val total: Long) : UpdatePhase
    data class NeedsPermission(val release: Release, val file: File) : UpdatePhase
    /** verifying = checking the file's signature; else the system installer is open. */
    data class Installing(val release: Release, val verifying: Boolean) : UpdatePhase
    data class Failed(val release: Release, val message: String) : UpdatePhase
}
