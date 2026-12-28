package io.github.muserooms.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.muserooms.muse.protocol.CommandFailure
import io.github.muserooms.phone.CallRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The notices on screen, newest first, and what the owner chose about them. Pure; [PhoneNotices] holds one. */
internal class NoticeShelf(private val max: Int = 2) {
    var shown: List<PhoneNotice> = emptyList()
        private set

    /** Puts [n] on top; the oldest beyond [max] drops off. A notice the phone sent again replaces itself. */
    fun add(n: PhoneNotice) {
        shown = (listOf(n) + shown.filter { it.uid != n.uid }).take(max)
    }

    /** Takes [uid] off; whether it was shown. */
    fun remove(uid: Int): Boolean {
        val before = shown.size
        shown = shown.filter { it.uid != uid }
        return shown.size != before
    }

    fun clear() { shown = emptyList() }
}

/** What the iPhone said lately, kept on the device: newest last, a week and [max] entries at most. Pure. */
internal class NoticeLog(private val max: Int = 500, private val keepMs: Long = 7 * 24 * 60 * 60 * 1000L) {
    /** One notification or phone call, with everything the phone told; [at] in epoch milliseconds. */
    data class Entry(
        val at: Long, val call: Boolean, val app: String, val appName: String, val title: String, val message: String,
        val subtitle: String = "", val phoneTime: String = "", val category: Int = 0,
        val number: String = "",
        /** What came of a call ([CallRecord.Outcome], in lower case); empty for one kept by an older version. */
        val outcome: String = "", val here: Boolean = false, val talkSeconds: Long = 0,
    )

    var entries: List<Entry> = emptyList()
        private set

    fun add(e: Entry, now: Long) { entries = (entries + e).let { prune(it, now) } }

    fun prune(now: Long) { entries = prune(entries, now) }

    private fun prune(list: List<Entry>, now: Long) = list.filter { now - it.at < keepMs }.takeLast(max)

    fun clear() { entries = emptyList() }

    fun toJson(): String = org.json.JSONArray().apply {
        entries.forEach { e ->
            put(JSONObject().put("at", e.at).put("call", e.call).put("app", e.app).put("app_name", e.appName)
                .put("title", e.title).put("subtitle", e.subtitle).put("message", e.message)
                .put("phone_time", e.phoneTime).put("category", e.category)
                .put("number", e.number).put("outcome", e.outcome).put("here", e.here).put("talk_seconds", e.talkSeconds))
        }
    }.toString()

    /** Reads what [toJson] wrote; an entry that does not read is skipped, the rest are kept. */
    fun load(json: String, now: Long) {
        val a = runCatching { org.json.JSONArray(json) }.getOrNull()
        entries = (0 until (a?.length() ?: 0)).mapNotNull { i ->
            runCatching {
                val o = a!!.getJSONObject(i)
                Entry(o.getLong("at"), o.optBoolean("call"), o.optString("app"), o.optString("app_name"),
                    o.optString("title"), o.optString("message"), o.optString("subtitle"), o.optString("phone_time"),
                    o.optInt("category"), o.optString("number"), o.optString("outcome"), o.optBoolean("here"), o.optLong("talk_seconds"))
            }.getOrNull()
        }.let { prune(it, now) }
    }

    /** Apple's notification categories, by number. */
    private fun categoryName(c: Int) = when (c) {
        1 -> "incoming_call"; 2 -> "missed_call"; 3 -> "voicemail"; 4 -> "social"; 5 -> "schedule"; 6 -> "email"
        12 -> "active_call"; 7 -> "news"; 8 -> "health_and_fitness"; 9 -> "business_and_finance"; 10 -> "location"; 11 -> "entertainment"
        else -> "other"
    }

    private fun JSONObject.putCall(e: Entry) {
        if (e.number.isNotEmpty()) put("number", e.number)
        put("outcome", e.outcome.ifEmpty { "unknown" })
        if (e.talkSeconds > 0) put("talk_seconds", e.talkSeconds).put("talked_on", if (e.here) "echo_show" else "iphone")
    }

    /** The answer to phone.notifications: newest first, at most [limit], local times; [calls] picks only calls or only the rest. */
    fun listJson(limit: Int, zone: java.time.ZoneId, now: Long, calls: Boolean? = null): JSONObject {
        val fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        val items = org.json.JSONArray()
        entries.asReversed().filter { calls == null || it.call == calls }.take(limit).forEach { e ->
            items.put(JSONObject()
                .put("time", java.time.Instant.ofEpochMilli(e.at).atZone(zone).format(fmt))
                .put("minutes_ago", ((now - e.at) / 60_000L).coerceAtLeast(0))
                .put("kind", if (e.call) "call" else "notification")
                .put("app", e.appName.ifEmpty { e.app })
                .put("bundle_id", e.app)
                .put("category", categoryName(e.category))
                .put("title", e.title)
                .put("subtitle", e.subtitle)
                .put("message", e.message)
                .apply { if (e.call) putCall(e) })
        }
        return JSONObject().put("count", items.length()).put("items", items)
    }
}

/**
 * The set iPhone's notifications on the home screen: shown as they come, each gone after a few
 * seconds, when the phone clears it, or when the owner swipes it up. The owner can turn off all of
 * them or any app that has sent one; what is off is neither shown nor kept. What shows, and each
 * ringing call, is kept on the device ([NoticeLog]) for Muse to read if the owner allows it. App names
 * and icons are kept too.
 */
internal object PhoneNotices {
    private const val TAG = "MuseRoomsNotices"
    /** How long a notice stays, like a phone's banner but long enough to read across a room. */
    const val SHOW_MS = 8_000L
    private const val PREFS = "phone_notices"
    private const val ICON_DIR = "app_icons"
    /** A failed icon lookup is tried again after a day. */
    private const val ICON_RETRY_MS = 24 * 60 * 60 * 1000L

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** One writer for the log file, so writes and the owner's "clear" happen in order. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private var context: Context? = null
    private val shelf = NoticeShelf()
    private val timers = HashMap<Int, Runnable>()
    /** When each notice on the shelf came, for the ones that came with a call. */
    private val arrived = HashMap<Int, Long>()
    /** The phone is ringing: the call has the screen, and its app's own notice is not shown beside it. */
    private var ringing = false
    /** A notice this close before the ring is taken as the calling app's own. */
    private const val WITH_CALL_MS = 4_000L

    private val _shown = MutableStateFlow<List<PhoneNotice>>(emptyList())
    val shown: StateFlow<List<PhoneNotice>> = _shown

    /** An app that has sent a notice: its bundle id, its name, and whether the owner lets it show. */
    data class App(val id: String, val name: String, val on: Boolean)

    private val _apps = MutableStateFlow<List<App>>(emptyList())
    val apps: StateFlow<List<App>> = _apps

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled

    /** Whether Muse may read the notifications kept on the device (off by default: they go to Muse's servers). */
    private val _museReads = MutableStateFlow(false)
    val museReads: StateFlow<Boolean> = _museReads
    private val log = NoticeLog()
    private const val LOG_FILE = "phone_notices.json"

    /** Icons loaded so far, by bundle id; a missing key is not looked up yet. */
    private val _icons = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val icons: StateFlow<Map<String, Bitmap>> = _icons

    fun initialize(ctx: Context) {
        if (context != null) return
        context = ctx.applicationContext
        val p = prefs() ?: return
        _enabled.value = p.getBoolean("enabled", true)
        _museReads.value = p.getBoolean("muse_reads", false)
        _apps.value = readApps()
        val text = runCatching { logFile(ctx).readFully().toString(Charsets.UTF_8) }.getOrNull()
        if (text != null) synchronized(log) { log.load(text, System.currentTimeMillis()) }
    }

    private fun prefs() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Written whole each time, so a cut-off write leaves the last good copy. */
    private fun logFile(ctx: Context) = android.util.AtomicFile(File(ctx.filesDir, LOG_FILE))

    /** Writes the log as it is when the writer gets to it; the latest state always wins. */
    private fun save() {
        val ctx = context ?: return
        scope.launch(writer) {
            val json = synchronized(log) { if (log.entries.isEmpty()) null else log.toJson() }
            val f = logFile(ctx)
            if (json == null) { f.delete(); return@launch }
            runCatching {
                val out = f.startWrite()
                try { out.write(json.toByteArray(Charsets.UTF_8)); f.finishWrite(out) } catch (e: Exception) { f.failWrite(out); throw e }
            }.onFailure { Log.w(TAG, "log not saved: ${it.javaClass.simpleName}") }
        }
    }

    private fun readApps(): List<App> {
        val p = prefs() ?: return emptyList()
        val off = p.getStringSet("off", emptySet()).orEmpty()
        val names = runCatching { JSONObject(p.getString("names", "{}") ?: "{}") }.getOrElse { JSONObject() }
        return names.keys().asSequence().map { App(it, names.optString(it), it !in off) }.sortedBy { it.name.lowercase() }.toList()
    }

    /** The owner's switch for every iPhone notice. */
    fun setEnabled(on: Boolean) {
        prefs()?.edit()?.putBoolean("enabled", on)?.apply()
        _enabled.value = on
        if (!on) clear()
    }

    /** The owner's switch for Muse reading them; what is kept stays on the device either way. */
    private val _museAsk = MutableStateFlow<CompletableDeferred<OwnerAsk.Answer>?>(null)
    /** Muse is waiting to read the notices: the screen asks the owner, who answers with [answerMuse]. */
    val museAsk: StateFlow<CompletableDeferred<OwnerAsk.Answer>?> = _museAsk
    private const val ASK_WAIT_MS = 40_000L

    fun answerMuse(answer: OwnerAsk.Answer) {
        _museAsk.value?.complete(answer)
    }

    /** Waits for the owner's answer on the screen or by voice; null when nobody answers. */
    private suspend fun askOwner(): OwnerAsk.Answer? {
        val ask = CompletableDeferred<OwnerAsk.Answer>()
        if (!_museAsk.compareAndSet(null, ask)) throw CommandFailure("busy", "The owner is already being asked. Wait for that answer.")
        return try {
            withTimeoutOrNull(ASK_WAIT_MS) { ask.await() }
        } finally {
            _museAsk.compareAndSet(ask, null)
        }
    }

    fun setMuseReads(on: Boolean) {
        prefs()?.edit()?.putBoolean("muse_reads", on)?.apply()
        _museReads.value = on
    }

    /** How many are kept now. */
    fun logSize(): Int = synchronized(log) { log.prune(System.currentTimeMillis()); log.entries.size }

    /** Drops what was kept: the owner's button, or a new owner. */
    fun forgetLog() {
        synchronized(log) { log.clear() }
        save()
    }

    /** A new owner: nothing of the last one's is kept, and Muse may not read until they allow it. */
    fun forgetOwner() {
        forgetLog()
        setMuseReads(false)
    }

    /** A call that is over, with all the phone said about it, for the log. */
    fun recordCall(call: CallRecord) {
        val n = call.notice
        keep(NoticeLog.Entry(call.at, true, n?.app.orEmpty(), n?.appName.orEmpty(), n?.title.orEmpty(), n?.body.orEmpty(),
            n?.subtitle.orEmpty(), n?.date.orEmpty(), n?.category ?: 0, call.number, call.outcome.name.lowercase(), call.here,
            call.talkMs / 1000))
    }

    private fun keep(e: NoticeLog.Entry) {
        synchronized(log) { log.add(e, System.currentTimeMillis()) }
        save()
    }

    /** The answer to Muse's phone.notifications. */
    suspend fun listForMuse(limit: Int, calls: Boolean? = null): JSONObject {
        if (!_museReads.value) when (askOwner()) {
            OwnerAsk.Answer.ALWAYS -> setMuseReads(true)
            OwnerAsk.Answer.ONCE -> Unit
            OwnerAsk.Answer.DENY -> throw CommandFailure("declined",
                "The owner said no to reading the iPhone's notifications this time. Do not ask again unless they ask you to.")
            null -> throw CommandFailure("no_answer",
                "The owner did not answer the question on the Echo Show. Tell them it is waiting for their answer, then try again only if they want.")
        }
        val now = System.currentTimeMillis()
        return synchronized(log) { log.prune(now); log.listJson(limit, java.time.ZoneId.systemDefault(), now, calls) }
    }

    /** The owner's switch for one app. */
    fun setAppOn(id: String, on: Boolean) {
        val p = prefs() ?: return
        val off = p.getStringSet("off", emptySet()).orEmpty().toMutableSet()
        if (on) off.remove(id) else off.add(id)
        p.edit().putStringSet("off", off).apply()
        _apps.value = readApps()
        if (!on) main.post { shelf.shown.filter { it.app == id }.forEach { remove(it.uid) } }
    }

    /** Whether the phone should be asked about new notices at all. */
    fun wanted(): Boolean = _enabled.value

    /**
     * A new notification on the phone; from the main thread. Its app joins the list either way; one
     * the owner turned off (all, or its app) is neither kept nor shown. While the phone rings it is
     * kept but not shown.
     */
    fun add(n: PhoneNotice) {
        remember(n.app, n.appName)
        if (!_enabled.value || _apps.value.any { it.id == n.app && !it.on }) return
        keep(NoticeLog.Entry(System.currentTimeMillis(), false, n.app, n.appName, n.title, n.body.ifEmpty { n.message },
            n.subtitle, n.date, n.category))
        if (ringing) return
        Log.i(TAG, "notice shown")
        shelf.add(n)
        arrived[n.uid] = android.os.SystemClock.elapsedRealtime()
        timers.remove(n.uid)?.let(main::removeCallbacks)
        // One that dropped off the shelf needs no timer.
        timers.keys.filter { k -> shelf.shown.none { it.uid == k } }.forEach { main.removeCallbacks(timers.remove(it)!!); arrived.remove(it) }
        val t = Runnable { remove(n.uid) }
        timers[n.uid] = t
        main.postDelayed(t, SHOW_MS)
        publish()
        loadIcon(n.app)
    }

    /** The phone started ringing (or stopped); from any thread. */
    fun setRinging(on: Boolean) {
        main.post {
            ringing = on
            if (!on) return@post
            val now = android.os.SystemClock.elapsedRealtime()
            shelf.shown.filter { now - (arrived[it.uid] ?: 0L) < WITH_CALL_MS }.forEach { remove(it.uid) }
        }
    }

    /** The phone cleared it, its time ran out, or the owner swiped it away. */
    fun remove(uid: Int) {
        arrived.remove(uid)
        timers.remove(uid)?.let(main::removeCallbacks)
        if (shelf.remove(uid)) publish()
    }

    /** The phone went away: nothing it said stays on screen. */
    fun clear() {
        main.post {
            timers.values.forEach(main::removeCallbacks)
            timers.clear()
            arrived.clear()
            shelf.clear()
            publish()
        }
    }

    private fun publish() { _shown.value = shelf.shown }

    private fun remember(id: String, name: String) {
        if (id.isEmpty()) return
        val p = prefs() ?: return
        val names = runCatching { JSONObject(p.getString("names", "{}") ?: "{}") }.getOrElse { JSONObject() }
        if (names.optString(id, "") == name || (name.isEmpty() && names.has(id))) return
        names.put(id, name.ifEmpty { id })
        p.edit().putString("names", names.toString()).apply()
        _apps.value = readApps()
    }

    /** The icons of the apps in the list, for the settings: from the device, asked for once when missing. */
    fun loadIcons(ids: List<String>) = ids.forEach(::loadIcon)

    /** The iPhone has shared its notifications at least once: the "turn on sharing" hint is no longer needed. */
    fun markShared() {
        val p = prefs() ?: return
        if (!p.getBoolean("shared", false)) p.edit().putBoolean("shared", true).apply()
    }

    fun everShared(): Boolean = prefs()?.getBoolean("shared", false) ?: false

    /**
     * The app's icon, asked of Apple's App Store lookup by its bundle id once and kept on the device.
     * Only the bundle id leaves the Echo Show; Apple's own apps are found there too.
     */
    private fun loadIcon(id: String) {
        if (id.isEmpty() || id in _icons.value) return
        val ctx = context ?: return
        scope.launch {
            val dir = File(ctx.filesDir, ICON_DIR).apply { mkdirs() }
            val file = File(dir, "${id.replace(Regex("[^A-Za-z0-9._-]"), "_")}.png")
            val miss = File(dir, "${file.name}.miss")
            val bitmap = if (file.exists()) BitmapFactory.decodeFile(file.path) else {
                if (miss.exists() && System.currentTimeMillis() - miss.lastModified() < ICON_RETRY_MS) return@launch
                val fetched = runCatching { fetchIcon(id) }.onFailure { Log.i(TAG, "no icon: ${it.javaClass.simpleName}") }.getOrNull()
                if (fetched == null) { miss.writeText(""); return@launch }
                miss.delete()
                file.writeBytes(fetched)
                BitmapFactory.decodeByteArray(fetched, 0, fetched.size)
            } ?: return@launch
            _icons.update { it + (id to bitmap) }
        }
    }

    private fun fetchIcon(id: String): ByteArray? {
        val lookup = "https://itunes.apple.com/lookup?bundleId=" + URLEncoder.encode(id, "UTF-8")
        val json = JSONObject(String(get(lookup, 256 * 1024), Charsets.UTF_8))
        val result = json.optJSONArray("results")?.optJSONObject(0) ?: return null
        val art = result.optString("artworkUrl100").ifEmpty { result.optString("artworkUrl60") }
        if (!art.startsWith("https://")) return null
        // 100 px is enough for a card on a 960 x 480 screen.
        return get(art, 512 * 1024)
    }

    private fun get(url: String, max: Int): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", "muse-rooms")
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > max) throw java.io.IOException("too large")
                }
                out.toByteArray()
            }
        } finally {
            c.disconnect()
        }
    }
}
