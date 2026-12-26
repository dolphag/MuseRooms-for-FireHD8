package jp.nuits.echomuse.service

import android.content.Context
import android.graphics.BitmapFactory
import java.io.File
import java.time.LocalTime
import jp.nuits.muse.protocol.Command
import jp.nuits.muse.protocol.CommandFailure
import jp.nuits.muse.protocol.JsonType
import jp.nuits.muse.protocol.LinkSession
import jp.nuits.muse.protocol.Parameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A small card Muse made, shown under the clock on standby. */
data class Widget(
    val name: String, val file: File, val html: Boolean, val from: LocalTime?, val to: LocalTime?, val stamp: Long,
    /** On the right of Muse, with the clock; else on the left. */
    val right: Boolean = false,
    /** The whole side column (420x360, under the Muse mark) in place of the clock, else a card under it. */
    val full: Boolean = false,
) {
    /** Whether the daily window holds [now]; a window may run past midnight. */
    fun scheduledAt(now: LocalTime): Boolean {
        val f = from ?: return false
        val t = to ?: return false
        return if (f <= t) now >= f && now < t else now >= f || now < t
    }
}

/**
 * Widgets: fixed-size cards (HTML or a picture) Muse makes on its VM and saves here. Each
 * shows in its daily time window, or right away for a while when Muse calls widget.show.
 * One shows at a time, and Muse steps aside on the scene to make room for it.
 */
object WidgetControls {
    const val WIDTH = 420
    const val HEIGHT = 280
    const val FULL_HEIGHT = 360
    private const val MAX_HTML = 2 * 1024 * 1024
    private const val MAX_IMAGE = 4 * 1024 * 1024
    private const val MAX_WIDGETS = 12
    private const val MAX_MINUTES = 720
    private val NAME = Regex("[a-z0-9_-]{1,32}")
    private val HTML_EXT = setOf("html", "htm")
    private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "webp")

    private val _widgets = MutableStateFlow<List<Widget>>(emptyList())
    val widgets: StateFlow<List<Widget>> = _widgets

    /** The widget Muse asked to show now, until [until] (epoch ms). */
    data class Shown(val name: String, val until: Long)
    private val _shown = MutableStateFlow<Shown?>(null)
    val shown: StateFlow<Shown?> = _shown
    private var dir: File? = null

    fun load(ctx: Context) {
        dir = File(ctx.filesDir, "widgets").also { it.mkdirs() }
        reload()
    }

    private fun reload() {
        val d = dir ?: return
        _widgets.value = d.listFiles()?.filter { !it.name.startsWith(".") && it.extension.lowercase() in HTML_EXT + IMAGE_EXT }?.mapNotNull { f ->
            val meta = File(d, f.nameWithoutExtension + ".json").takeIf { it.exists() }?.let { runCatching { JSONObject(it.readText()) }.getOrNull() }
            Widget(f.nameWithoutExtension, f, f.extension.lowercase() in HTML_EXT,
                meta?.optString("from")?.let(::parseTime), meta?.optString("to")?.let(::parseTime), f.lastModified(),
                meta?.optString("side") == "right", meta?.optString("size") == "full")
        }?.sortedBy { it.name } ?: emptyList()
    }

    /** The widget to show at [nowMs]: one Muse just asked for, else the first whose window is open. */
    fun current(nowMs: Long, now: LocalTime): Widget? {
        val list = _widgets.value
        _shown.value?.let { s ->
            if (nowMs < s.until) list.firstOrNull { it.name == s.name }?.let { return it }
            else _shown.value = null
        }
        return list.firstOrNull { it.scheduledAt(now) }
    }

    /**
     * The widget for one side, when the owner taps that side of the screen: the one asked
     * for or scheduled there now, else the one on that side saved last.
     */
    fun forSide(right: Boolean, nowMs: Long, now: LocalTime): Widget? {
        current(nowMs, now)?.takeIf { it.right == right }?.let { return it }
        val side = _widgets.value.filter { it.right == right }
        return side.firstOrNull { it.scheduledAt(now) } ?: side.maxByOrNull { it.stamp }
    }

    /** Shows a saved widget from an adb broadcast, for checking the screen without Muse. */
    fun showLocally(name: String, minutes: Int): String {
        if (_widgets.value.none { it.name == name }) return "ERROR: no widget named $name"
        if (minutes <= 0) { _shown.value = null; return "OK: hidden" }
        _shown.value = Shown(name, System.currentTimeMillis() + minutes * 60_000L)
        return "OK: showing $name"
    }

    private fun parseTime(raw: String): LocalTime? =
        raw.trim().takeIf { it.isNotEmpty() }?.let { runCatching { LocalTime.parse(if (it.length == 4) "0$it" else it) }.getOrNull() }

    private fun checkName(raw: String): String {
        val name = raw.trim().lowercase()
        if (!NAME.matches(name)) throw CommandFailure("invalid_params", "Use a name of lowercase letters, digits, - or _")
        return name
    }

    fun commands(session: LinkSession, guard: () -> Unit): List<Command> = listOf(
        Command(
            name = "widget.save",
            description = "Save a small widget you made on this VM for the Echo Show standby screen, where it sits under the clock " +
                "(${WIDTH}x$HEIGHT px card, or ${WIDTH}x$FULL_HEIGHT px full column; single-file HTML up to 2 MiB, or a PNG/JPEG/WebP picture). " +
                "Give a daily window to show it then, or none and show it with widget.show. Saving the same name again updates it.",
            required = mapOf(
                "name" to Parameter(JsonType.STRING, "Widget name: lowercase letters, digits, - or _, up to 32 characters."),
                "path" to Parameter(JsonType.STRING, "File path on this VM, e.g. workspace/widgets/weather.html."),
            ),
            optional = mapOf(
                "from" to Parameter(JsonType.STRING, "Daily start time, HH:MM (device local time)."),
                "to" to Parameter(JsonType.STRING, "Daily end time, HH:MM; may be past midnight."),
                "side" to Parameter(JsonType.STRING, "left (default) or right of you; the clock moves to the same side."),
                "size" to Parameter(JsonType.STRING, "card (default, 420x280 under the clock) or full (420x360, the whole side column under the Muse mark; the clock is hidden)."),
            ),
            timeoutMs = 120_000L,
        ) { params ->
            guard()
            save(session, params, guard)
        },
        Command(
            name = "widget.show",
            description = "Show a saved widget on the Echo Show standby screen now, for a while, over any scheduled one.",
            required = mapOf("name" to Parameter(JsonType.STRING, "Widget name.")),
            optional = mapOf("minutes" to Parameter(JsonType.INTEGER, "How long, 1 to $MAX_MINUTES minutes; default 10.")),
        ) { params ->
            guard()
            val name = checkName(params.optString("name", ""))
            if (_widgets.value.none { it.name == name }) throw CommandFailure("not_found", "No widget named $name")
            val minutes = params.optInt("minutes", 10).coerceIn(1, MAX_MINUTES)
            _shown.value = Shown(name, System.currentTimeMillis() + minutes * 60_000L)
            JSONObject().put("showing", name).put("minutes", minutes)
        },
        Command(
            name = "widget.hide",
            description = "Hide the widget shown by widget.show. Scheduled widgets still show in their windows.",
        ) {
            guard()
            val was = _shown.value != null
            _shown.value = null
            JSONObject().put("hidden", was)
        },
        Command(
            name = "widget.list",
            description = "List the saved widgets with their daily windows, and the one shown now.",
        ) {
            guard()
            val now = LocalTime.now()
            JSONObject().put("size", "${WIDTH}x$HEIGHT").put("widgets", JSONArray(_widgets.value.map {
                JSONObject().put("name", it.name).put("kind", if (it.html) "html" else "image").put("side", if (it.right) "right" else "left").put("size", if (it.full) "full" else "card")
                    .put("from", it.from?.toString() ?: JSONObject.NULL).put("to", it.to?.toString() ?: JSONObject.NULL)
            })).put("showing", current(System.currentTimeMillis(), now)?.name ?: JSONObject.NULL)
        },
        Command(
            name = "widget.remove",
            description = "Delete a saved widget from the Echo Show.",
            required = mapOf("name" to Parameter(JsonType.STRING, "Widget name.")),
        ) { params ->
            guard()
            val name = checkName(params.optString("name", ""))
            val gone = dir?.listFiles()?.filter { it.nameWithoutExtension == name }?.map { it.delete() }?.any { it } == true
            if (_shown.value?.name == name) _shown.value = null
            reload()
            JSONObject().put("removed", gone)
        },
    )

    private suspend fun save(session: LinkSession, params: JSONObject, guard: () -> Unit): JSONObject {
        val name = checkName(params.optString("name", ""))
        val path = RoomControls.checkPath(params.optString("path", ""))
        val ext = path.substringAfterLast('.', "").lowercase()
        val html = ext in HTML_EXT
        if (!html && ext !in IMAGE_EXT) throw CommandFailure("unsupported", "Use an HTML page or a PNG, JPEG or WebP picture")
        val fromRaw = params.optString("from", "")
        val toRaw = params.optString("to", "")
        val from = parseTime(fromRaw)
        val to = parseTime(toRaw)
        if ((fromRaw.isNotBlank() && from == null) || (toRaw.isNotBlank() && to == null) || ((from == null) != (to == null))) {
            throw CommandFailure("invalid_params", "Give both from and to as HH:MM, or neither")
        }
        val side = params.optString("side", "left").trim().lowercase().ifEmpty { "left" }
        if (side != "left" && side != "right") throw CommandFailure("invalid_params", "side is left or right")
        val size = params.optString("size", "card").trim().lowercase().ifEmpty { "card" }
        if (size != "card" && size != "full") throw CommandFailure("invalid_params", "size is card or full")
        val h = if (size == "full") FULL_HEIGHT else HEIGHT
        val d = dir ?: throw CommandFailure("unavailable", "device unavailable")
        if (_widgets.value.none { it.name == name } && _widgets.value.size >= MAX_WIDGETS) {
            throw CommandFailure("full", "Up to $MAX_WIDGETS widgets; remove one first")
        }
        val got = RoomControls.fetch(session, path, if (html) MAX_HTML else MAX_IMAGE, d, ext)
        val tmp = got.file
        val info = withContext(Dispatchers.IO) {
            try { guard() } catch (e: Throwable) { tmp.delete(); throw e }
            val info = JSONObject()
            if (!html) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(tmp.absolutePath, o)
                if (o.outWidth <= 0 || o.outHeight <= 0) { tmp.delete(); throw CommandFailure("not_image", "Could not decode the picture") }
                info.put("width", o.outWidth).put("height", o.outHeight)
                if (o.outWidth * h != o.outHeight * WIDTH) info.put("note", "Not ${WIDTH}x$h in shape; it is cropped to fit")
            }
            d.listFiles()?.filter { it.nameWithoutExtension == name }?.forEach { it.delete() }
            if (!tmp.renameTo(File(d, "$name.$ext"))) { tmp.delete(); throw CommandFailure("failed", "Could not save the widget") }
            val meta = JSONObject().put("side", side).put("size", size)
            if (from != null && to != null) meta.put("from", from.toString()).put("to", to.toString())
            File(d, "$name.json").writeText(meta.toString())
            info
        }
        reload()
        return info.put("saved", name).put("bytes", got.size)
            .put("side", side).put("size", "${WIDTH}x$h").put("window", if (from != null) "$from-$to daily" else "none: show it with widget.show")
    }

    const val GUIDE = """
## Widgets on the screen
Small panels you make, on the left or right of you (you pick); the scene slides so you stand beside one. The owner taps either side of you to see that side's widget; a tap on you starts a call.
- A 420x280 card under the clock, or a 420x360 full column with no clock (for richer things, like a space you made). Single-file HTML or a picture. Fill the whole card with your own background (the device rounds the corners and adds a soft shadow), large text readable from 2 m, no scrolling or buttons. A soft, calm look that suits your scene.
- Make them for things worth a glance at a time of day (today's weather in the morning, the day's plan, a countdown); keep the content current by saving again.
- `widget.save` with a daily from/to window, or `widget.show` to show one now for a while; `widget.list`, `widget.hide`, `widget.remove`."""
}
