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
    /** A folder unpacked from a zip: [file] is its index.html, beside its scripts, styles and data. */
    val bundle: Boolean = false,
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
    private const val MAX_ZIP = 4 * 1024 * 1024
    private const val MAX_UNZIPPED = 12L * 1024 * 1024
    private const val MAX_ENTRIES = 100
    private const val MAX_DATA = 256 * 1024
    const val DATA_FILE = "data.json"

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
        _widgets.value = d.listFiles()?.filter { !it.name.startsWith(".") }?.mapNotNull { f ->
            val bundle = f.isDirectory
            val name = if (bundle) f.name else f.nameWithoutExtension
            val page = if (bundle) File(f, "index.html").takeIf { it.isFile } ?: return@mapNotNull null
                else f.takeIf { it.extension.lowercase() in HTML_EXT + IMAGE_EXT } ?: return@mapNotNull null
            val meta = File(d, "$name.json").takeIf { it.exists() }?.let { runCatching { JSONObject(it.readText()) }.getOrNull() }
            // A new data.json changes the stamp too, so the screen reloads the page.
            val stamp = if (bundle) maxOf(page.lastModified(), File(f, DATA_FILE).lastModified()) else page.lastModified()
            Widget(name, page, bundle || page.extension.lowercase() in HTML_EXT,
                meta?.optString("from")?.let(::parseTime), meta?.optString("to")?.let(::parseTime), stamp,
                meta?.optString("side") == "right", meta?.optString("size") == "full", bundle)
        }?.sortedBy { it.name } ?: emptyList()
    }

    /** Removes every saved form of a widget: a single file, an unpacked folder, or both. */
    private fun deleteWidget(d: File, name: String, keepMeta: Boolean): Boolean =
        d.listFiles()?.filter { (it.isDirectory && it.name == name) || (it.isFile && it.nameWithoutExtension == name && (!keepMeta || it.extension != "json")) }
            ?.map { it.deleteRecursively() }?.any { it } == true

    /**
     * Unpacks a widget zip into a fresh hidden folder in [d]. Refuses paths that climb out, too
     * many files or too many bytes, and a zip without index.html; a zip of one folder is
     * unpacked from inside that folder.
     */
    internal fun unpack(zip: File, d: File): File {
        val out = File(d, ".incoming-dir-${System.nanoTime()}")
        val root = out.canonicalFile
        try {
            var count = 0
            var total = 0L
            java.util.zip.ZipInputStream(zip.inputStream().buffered()).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    if (++count > MAX_ENTRIES) throw CommandFailure("too_many_files", "Up to $MAX_ENTRIES files in a widget zip")
                    val target = File(root, e.name).canonicalFile
                    if (!target.path.startsWith(root.path + File.separator)) throw CommandFailure("invalid_zip", "A path in the zip leaves its folder")
                    if (e.isDirectory) { target.mkdirs(); continue }
                    target.parentFile?.mkdirs()
                    target.outputStream().use { o ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = zin.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_UNZIPPED) throw CommandFailure("too_large", "The widget unpacks to more than ${MAX_UNZIPPED / (1024 * 1024)} MiB")
                            o.write(buf, 0, n)
                        }
                    }
                }
            }
            if (!File(root, "index.html").isFile) {
                val only = root.listFiles()?.singleOrNull()?.takeIf { it.isDirectory && File(it, "index.html").isFile }
                    ?: throw CommandFailure("no_index", "The zip needs an index.html at its top")
                val lifted = File(d, ".incoming-dir-${System.nanoTime()}")
                if (!only.renameTo(lifted)) throw CommandFailure("failed", "Could not unpack the widget")
                root.deleteRecursively()
                return lifted
            }
            return root
        } catch (e: CommandFailure) {
            out.deleteRecursively(); throw e
        } catch (e: java.util.zip.ZipException) {
            out.deleteRecursively(); throw CommandFailure("invalid_zip", "Could not read the zip")
        } catch (e: Exception) {
            out.deleteRecursively(); throw CommandFailure("failed", "Could not unpack the widget")
        }
    }

    /** Replaces data.json in a zip widget; the screen reloads the page if it is up. */
    private suspend fun saveData(session: LinkSession, params: JSONObject, guard: () -> Unit): JSONObject {
        val name = checkName(params.optString("name", ""))
        val path = RoomControls.checkPath(params.optString("path", ""))
        if (!path.lowercase().endsWith(".json")) throw CommandFailure("unsupported", "Data is a .json file")
        val d = dir ?: throw CommandFailure("unavailable", "device unavailable")
        val folder = File(d, name)
        if (_widgets.value.none { it.name == name && it.bundle } || !folder.isDirectory) {
            throw CommandFailure("not_found", "No zip widget named $name; data goes into a widget saved from a zip")
        }
        val got = RoomControls.fetch(session, path, MAX_DATA, d, "json")
        val tmp = got.file
        withContext(Dispatchers.IO) {
            try {
                guard()
                val text = tmp.readText()
                val t = text.trimStart()
                if (t.startsWith("[")) JSONArray(text) else JSONObject(text)
            } catch (e: CommandFailure) {
                tmp.delete(); throw e
            } catch (e: Throwable) {
                tmp.delete(); throw CommandFailure("invalid_json", "The data is not valid JSON")
            }
            if (!tmp.renameTo(File(folder, DATA_FILE))) { tmp.delete(); throw CommandFailure("failed", "Could not save the data") }
        }
        reload()
        return JSONObject().put("saved", "$name/$DATA_FILE").put("bytes", got.size)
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
                "(${WIDTH}x$HEIGHT px card, or ${WIDTH}x$FULL_HEIGHT px full column): a zip with index.html at its top and its scripts, styles, images and data.json beside it (up to 4 MiB), " +
                "a single-file HTML page up to 2 MiB, or a PNG/JPEG/WebP picture. " +
                "Give a daily window to show it then, or none and show it with widget.show. Saving the same name again updates it.",
            required = mapOf(
                "name" to Parameter(JsonType.STRING, "Widget name: lowercase letters, digits, - or _, up to 32 characters."),
                "path" to Parameter(JsonType.STRING, "File path on this VM, e.g. workspace/widgets/news.zip or workspace/widgets/weather.html."),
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
            name = "widget.save_data",
            description = "Replace data.json in a widget saved from a zip, without sending the zip again (JSON up to 256 KiB). " +
                "The page reads it with fetch('data.json'); it reloads on screen when the data changes.",
            required = mapOf(
                "name" to Parameter(JsonType.STRING, "Name of a widget saved from a zip."),
                "path" to Parameter(JsonType.STRING, "JSON file path on this VM, e.g. workspace/widgets/news-data.json."),
            ),
            timeoutMs = 60_000L,
        ) { params ->
            guard()
            saveData(session, params, guard)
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
                JSONObject().put("name", it.name).put("kind", if (it.bundle) "zip" else if (it.html) "html" else "image").put("side", if (it.right) "right" else "left").put("size", if (it.full) "full" else "card")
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
            val gone = dir?.let { deleteWidget(it, name, keepMeta = false) } == true
            if (_shown.value?.name == name) _shown.value = null
            reload()
            JSONObject().put("removed", gone)
        },
    )

    private suspend fun save(session: LinkSession, params: JSONObject, guard: () -> Unit): JSONObject {
        val name = checkName(params.optString("name", ""))
        val path = RoomControls.checkPath(params.optString("path", ""))
        val ext = path.substringAfterLast('.', "").lowercase()
        val zip = ext == "zip"
        val html = ext in HTML_EXT
        if (!zip && !html && ext !in IMAGE_EXT) throw CommandFailure("unsupported", "Use a zip with index.html, an HTML page, or a PNG, JPEG or WebP picture")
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
        val got = RoomControls.fetch(session, path, if (zip) MAX_ZIP else if (html) MAX_HTML else MAX_IMAGE, d, ext)
        val tmp = got.file
        val info = withContext(Dispatchers.IO) {
            try { guard() } catch (e: Throwable) { tmp.delete(); throw e }
            val info = JSONObject()
            if (zip) {
                val folder = try { unpack(tmp, d) } finally { tmp.delete() }
                deleteWidget(d, name, keepMeta = true)
                if (!folder.renameTo(File(d, name))) { folder.deleteRecursively(); throw CommandFailure("failed", "Could not save the widget") }
                info.put("kind", "zip").put("files", File(d, name).walkTopDown().count { it.isFile })
            } else if (!html) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(tmp.absolutePath, o)
                if (o.outWidth <= 0 || o.outHeight <= 0) { tmp.delete(); throw CommandFailure("not_image", "Could not decode the picture") }
                info.put("width", o.outWidth).put("height", o.outHeight)
                if (o.outWidth * h != o.outHeight * WIDTH) info.put("note", "Not ${WIDTH}x$h in shape; it is cropped to fit")
            }
            if (!zip) {
                deleteWidget(d, name, keepMeta = true)
                if (!tmp.renameTo(File(d, "$name.$ext"))) { tmp.delete(); throw CommandFailure("failed", "Could not save the widget") }
            }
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
- A 420x280 card under the clock, or a 420x360 full column with no clock. A zip (index.html at the top, with its own JS, CSS, images and data.json), single-file HTML, or a picture. Pages run offline from the device: keep everything in the zip. Fill the whole card with your own background (the device rounds the corners and adds a soft shadow), large text readable from 2 m, no scrolling or buttons.
- Make them for things worth a glance at a time of day (today's weather in the morning, the day's plan, a countdown); keep the content current by saving again. A soft, calm look that suits your scene.
- For content that changes (news, weather), make the page read data.json, then refresh just the data with `widget.save_data`.
- `widget.save` with a daily from/to window, or `widget.show` to show one now for a while; `widget.list`, `widget.hide`, `widget.remove`."""
}
