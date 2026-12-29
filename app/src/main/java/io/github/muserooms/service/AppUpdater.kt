package io.github.muserooms.service

import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import io.github.muserooms.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Keeps the app up to date from the repository's GitHub Releases, without a computer.
 *
 * Now and then it reads the latest release; a newer one shows on the standby screen ([available]).
 * It installs when the owner taps Update in the settings, or by itself at the hour the owner set
 * ([autoOn], [autoHour]). It downloads the APK and SHA256SUMS, and installs the APK only when the checksum
 * matches, the package is this app, the version code is higher and the signing certificate is the
 * one this app is signed with. It installs only while no call runs; as the device owner the app
 * installs without asking. After the install, [BootReceiver] starts the new version
 * (MY_PACKAGE_REPLACED).
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val RELEASES = "https://api.github.com/repos/${BuildConfig.UPDATE_REPOSITORY}/releases/latest"
    private const val FIRST_CHECK_MS = 3 * 60_000L
    private const val CHECK_EVERY_MS = 6 * 60 * 60_000L
    private const val TICK_MS = 60_000L
    /** The hour automatic updates install at, until the owner picks another (or off). */
    const val DEFAULT_HOUR = 3
    const val OFF = -1
    private const val IDLE_POLL_MS = 30_000L
    private const val MAX_APK = 64L * 1024 * 1024
    private const val MAX_SUMS = 64 * 1024
    private const val FREE_MARGIN = 32L * 1024 * 1024
    private const val TIMEOUT_MS = 30_000
    private const val PREFS = "app_update"
    private const val KEY_HOUR = "auto_hour"
    private const val KEY_ON = "auto_on"
    private const val KEY_DAY = "auto_day"
    private const val STATUS_ACTION = "io.github.muserooms.UPDATE_STATUS"

    data class Release(val version: String, val apkUrl: String, val apkName: String, val sumsUrl: String, val date: String = "")

    /** A newer version and the day it was released ("2026-12-28", or empty). */
    data class Found(val version: String, val date: String)

    private val _autoOn = MutableStateFlow(true)
    /** Whether a newer release installs by itself every day at [autoHour]. */
    val autoOn: StateFlow<Boolean> = _autoOn
    private val _autoHour = MutableStateFlow(DEFAULT_HOUR)
    /** The hour (0-23) a newer release installs by itself while [autoOn]. */
    val autoHour: StateFlow<Int> = _autoHour
    private val _available = MutableStateFlow<Found?>(null)
    /** The newer version found by the last check, shown on the standby screen. */
    val available: StateFlow<Found?> = _available
    private val _working = MutableStateFlow(false)
    /** True while it checks, downloads or installs. */
    val working: StateFlow<Boolean> = _working
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null
    private val running = Mutex()
    private var loop: Job? = null

    fun load(ctx: Context) {
        appContext = ctx.applicationContext
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also {
            _autoOn.value = it.getBoolean(KEY_ON, true)
            _autoHour.value = it.getInt(KEY_HOUR, DEFAULT_HOUR).takeIf { h -> h in 0..23 } ?: DEFAULT_HOUR
        }
        File(ctx.cacheDir, "update").deleteRecursively()
    }

    fun setAutoOn(on: Boolean) {
        _autoOn.value = on
        prefs?.edit()?.putBoolean(KEY_ON, on)?.apply()
    }

    fun setAutoHour(hour: Int) {
        if (hour !in 0..23) return
        _autoHour.value = hour
        prefs?.edit()?.putInt(KEY_HOUR, hour)?.apply()
    }

    /** Whether this app can update itself: a release build that is the device owner. */
    fun canUpdate(): Boolean = !BuildConfig.DEBUG && appContext?.let { isDeviceOwner(it) } == true

    /**
     * Checks a few minutes after start and then every six hours; at the hour the owner set, once
     * a day, installs a newer release.
     */
    fun start(scope: CoroutineScope, busy: () -> Boolean) {
        if (loop != null) return
        // A debug build is signed with another key: a release could never replace it.
        if (BuildConfig.DEBUG) return
        loop = scope.launch {
            delay(FIRST_CHECK_MS)
            var lastCheck = 0L
            while (true) {
                val now = System.currentTimeMillis()
                if (now - lastCheck >= CHECK_EVERY_MS) {
                    lastCheck = now
                    runCatching { check() }.onFailure { note("check failed: ${it.message}") }
                }
                val today = java.time.LocalDate.now().toString()
                if (autoDue(if (_autoOn.value) _autoHour.value else OFF, java.time.LocalTime.now(), prefs?.getString(KEY_DAY, null), today)) {
                    prefs?.edit()?.putString(KEY_DAY, today)?.apply()
                    runCatching { update(busy) }.onFailure { note("update failed: ${it.message}") }
                }
                delay(TICK_MS)
            }
        }
    }

    /** True in the set hour, once a day. */
    fun autoDue(hour: Int, now: java.time.LocalTime, lastDay: String?, today: String): Boolean =
        hour in 0..23 && now.hour == hour && lastDay != today

    /** Reads the latest release; sets [available] when it is newer. Returns it, or null. */
    suspend fun check(): Release? {
        _working.value = true
        try {
            val release = parseRelease(get(RELEASES, 256 * 1024).toString(Charsets.UTF_8))
            val newer = release?.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
            _available.value = newer?.let { Found(it.version, it.date) }
            if (newer != null) note("found ${newer.version}")
            return newer
        } finally { _working.value = running.isLocked }
    }

    /** Installs a valid newer release, if there is one. Returns what happened. */
    suspend fun update(busy: () -> Boolean): String = running.withLock {
        _working.value = true
        try { doUpdate(busy) } finally { _working.value = false }
    }

    private suspend fun doUpdate(busy: () -> Boolean): String {
        val ctx = appContext ?: return "not ready"
        if (!isDeviceOwner(ctx)) return note("skipped: not the device owner, so it cannot install by itself")
        val release = check() ?: return "up to date (${BuildConfig.VERSION_NAME})"
        _working.value = true
        val sums = get(release.sumsUrl, MAX_SUMS).toString(Charsets.UTF_8)
        val want = checksumFor(sums, release.apkName) ?: return note("${release.version}: no checksum for ${release.apkName}")
        val dir = File(ctx.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
        val apk = File(dir, "update.apk")
        try {
            val got = download(release.apkUrl, apk, dir)
            if (!got.equals(want, ignoreCase = true)) return note("${release.version}: checksum does not match")
            val problem = verifyPackage(ctx, apk)
            if (problem != null) return note("${release.version}: $problem")
            // Never in the middle of a call: the install restarts the app.
            while (busy()) delay(IDLE_POLL_MS)
            note("installing ${release.version}")
            install(ctx, apk, busy)
            return "installing ${release.version}"
        } finally {
            // The installer has its own copy once the session is committed.
            apk.delete()
        }
    }

    private fun note(text: String): String {
        Log.i(TAG, text)
        CallDiagnostics.note("update $text")
        return text
    }

    private fun isDeviceOwner(ctx: Context): Boolean =
        (ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).isDeviceOwnerApp(ctx.packageName)

    /** The release's version and assets, or null when it has no APK or no SHA256SUMS. */
    fun parseRelease(json: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Release? {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val version = o.optString("tag_name").removePrefix("v")
        if (parseVersion(version) == null) return null
        val assets = o.optJSONArray("assets") ?: return null
        var apk: Pair<String, String>? = null
        var sums: String? = null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name")
            val url = a.optString("browser_download_url")
            if (!url.startsWith("https://github.com/")) continue
            when {
                name == "SHA256SUMS" -> sums = url
                name.endsWith(".apk") && apk == null -> apk = name to url
            }
        }
        val (apkName, apkUrl) = apk ?: return null
        // GitHub gives the time in UTC; the day is the device's (a release at 0:30 in Tokyo is that day).
        val date = runCatching {
            java.time.Instant.parse(o.optString("published_at")).atZone(zone).toLocalDate().toString()
        }.getOrDefault("")
        return Release(version, apkUrl, apkName, sums ?: return null, date)
    }

    /** "1.2.3" as numbers; null for anything else. */
    fun parseVersion(v: String): List<Int>? {
        val parts = v.split('.')
        if (parts.size != 3) return null
        return parts.map { p -> p.toIntOrNull()?.takeIf { it >= 0 && p == it.toString() } ?: return null }
    }

    fun isNewer(candidate: String, current: String): Boolean {
        val a = parseVersion(candidate) ?: return false
        val b = parseVersion(current) ?: return false
        for (i in 0..2) if (a[i] != b[i]) return a[i] > b[i]
        return false
    }

    /** The SHA-256 for [name] in a sha256sum listing ("<hex>  <name>" or "<hex> *<name>"). */
    fun checksumFor(sums: String, name: String): String? = sums.lineSequence().mapNotNull { line ->
        val m = Regex("^([0-9a-fA-F]{64}) [ *](.+)$").find(line.trim()) ?: return@mapNotNull null
        m.groupValues[1].takeIf { m.groupValues[2] == name }
    }.firstOrNull()

    private fun open(url: String): HttpURLConnection {
        var target = URL(url)
        repeat(5) {
            if (target.protocol != "https") throw IOException("not https: ${target.host}")
            val c = target.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            c.setRequestProperty("User-Agent", "muse-rooms-updater")
            c.setRequestProperty("Accept", if (url.startsWith("https://api.github.com/")) "application/vnd.github+json" else "application/octet-stream")
            when (c.responseCode) {
                in 200..299 -> return c
                301, 302, 303, 307, 308 -> {
                    val next = c.getHeaderField("Location") ?: throw IOException("redirect without a location")
                    c.disconnect()
                    target = URL(target, next)
                }
                else -> { c.disconnect(); throw IOException("HTTP ${c.responseCode} from ${target.host}") }
            }
        }
        throw IOException("too many redirects")
    }

    /** What [url] answers over https, up to [max] bytes. */
    internal fun get(url: String, max: Int): ByteArray {
        val c = open(url)
        try {
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > max) throw IOException("response too large")
                }
                return out.toByteArray()
            }
        } finally { c.disconnect() }
    }

    /** Saves [url] to [dest] and returns its SHA-256 in hex. */
    private fun download(url: String, dest: File, dir: File): String {
        val c = open(url)
        try {
            val length = c.contentLengthLong
            if (length > MAX_APK) throw IOException("APK too large")
            if (dir.usableSpace < maxOf(length, 0L) + FREE_MARGIN) throw IOException("not enough free space")
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            c.inputStream.use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_APK) throw IOException("APK too large")
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        } finally { c.disconnect() }
    }

    /** Null when the APK is this app, newer, and signed with the same certificate. */
    private fun verifyPackage(ctx: Context, apk: File): String? {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val candidate = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return "not an APK"
        if (candidate.packageName != ctx.packageName) return "another app (${candidate.packageName})"
        val installed = pm.getPackageInfo(ctx.packageName, flags)
        if (versionCode(candidate) <= versionCode(installed)) return "not a newer version code"
        val a = certificates(candidate)
        if (a.isEmpty() || a != certificates(installed)) return "signed with another certificate"
        return null
    }

    @Suppress("DEPRECATION")
    private fun versionCode(p: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun certificates(p: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val info = p.signingInfo ?: return emptySet()
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else p.signatures
        return sigs.orEmpty().map { s ->
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    /**
     * Writes [apk] into an installer session and commits it. Writing takes a few seconds, so [busy] is
     * asked again just before the commit: a call that started meanwhile is not cut. A session that
     * fails on the way is abandoned.
     */
    private suspend fun install(ctx: Context, apk: File, busy: () -> Boolean) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(apk.length())
        }
        val id = installer.createSession(params)
        val session = installer.openSession(id)
        try {
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            while (busy()) delay(IDLE_POLL_MS)
            val status = Intent(STATUS_ACTION).setPackage(ctx.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(ctx, id, status, flags)
            session.commit(pending.intentSender)
            session.close()
        } catch (e: Throwable) {
            runCatching { session.abandon() }
            throw e
        }
    }

    /** The installer's answer. Success is not seen here: the app is replaced and restarts. */
    class StatusReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            if (status == PackageInstaller.STATUS_SUCCESS) return
            val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
            // Not the device owner any more: the system asks the user. Never prompt on the kiosk.
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                note("install needs the user; skipped")
                return
            }
            note("install failed ($status) $message")
        }
    }
}
