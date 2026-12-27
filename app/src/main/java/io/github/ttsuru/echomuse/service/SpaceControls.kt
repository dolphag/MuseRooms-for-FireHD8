package io.github.ttsuru.echomuse.service

import io.github.ttsuru.muse.protocol.Command
import io.github.ttsuru.muse.protocol.CommandFailure
import io.github.ttsuru.muse.protocol.JsonType
import io.github.ttsuru.muse.protocol.Parameter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Opens muse.ai full screen on the Echo Show when the owner asks, so their spaces can be
 * seen there. Spaces have no URL of their own or SDK API; the web app at muse.ai is the
 * only way in, after the owner signs in on the device once.
 */
object SpaceControls {
    const val HOME = "https://muse.ai/"
    private val HOSTS = setOf("muse.ai", "www.muse.ai")

    /** Sites the muse.ai panel may move to: muse.ai and the accounts its sign-in may go through. */
    private val NAVIGABLE = listOf("muse.ai", "meta.com", "facebook.com", "instagram.com", "google.com", "apple.com")

    /** Whether the panel may move to [host]: https only, muse.ai or a sign-in site, or a subdomain of one. */
    fun mayNavigate(scheme: String?, host: String?): Boolean {
        if (scheme?.lowercase() != "https" || host == null) return false
        val h = host.lowercase().trimEnd('.')
        return NAVIGABLE.any { h == it || h.endsWith(".$it") }
    }

    /** The page to show, or null when muse.ai is closed. The stamp reopens the same page. */
    data class Request(val url: String, val stamp: Long = System.nanoTime())

    private val _open = MutableStateFlow<Request?>(null)
    val open: StateFlow<Request?> = _open

    fun show(url: String = HOME) { _open.value = Request(url) }
    fun close() { _open.value = null }

    /** A muse.ai address from what Muse sent: empty means the home page, a path is joined to it. */
    fun resolve(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return HOME
        val url = if (t.startsWith("/")) "https://muse.ai$t" else t
        val uri = android.net.Uri.parse(url)
        if (uri.scheme != "https" || uri.host?.lowercase() !in HOSTS) {
            throw CommandFailure("invalid_params", "Only https://muse.ai addresses can be opened")
        }
        return url
    }

    fun commands(guard: () -> Unit): List<Command> = listOf(
        Command(
            name = "display.open_muse",
            description = "Open muse.ai (your web app, with the owner's spaces) full screen on the Echo Show. " +
                "Only when the owner asks, e.g. to open a space on the screen. They pick the space on the screen and close it with its close button.",
            optional = mapOf(
                "url" to Parameter(JsonType.STRING, "A muse.ai address or path, if you know the page; default the muse.ai home page."),
            ),
        ) { params ->
            guard()
            val url = resolve(params.optString("url", ""))
            show(url)
            JSONObject().put("opened", url)
                .put("note", "If muse.ai asks the owner to sign in, they do it on the screen themselves.")
        },
        Command(
            name = "display.close_muse",
            description = "Close muse.ai on the Echo Show and return to the home screen.",
        ) {
            guard()
            val was = _open.value != null
            close()
            JSONObject().put("closed", was)
        },
    )

    const val GUIDE = """
## muse.ai on the screen
- When the owner asks to open a space (or muse.ai) on the screen, call `display.open_muse`; `display.close_muse` closes it. Only on request."""
}
