package io.github.ttsuru.echomuse.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Message
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import io.github.ttsuru.echomuse.service.SpaceControls
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import io.github.ttsuru.echomuse.screen.ScreenGeometry

/**
 * muse.ai full screen, opened when the owner asks Muse for it. A thin bar on top holds
 * back and close, so nothing covers the web app. Sign-in stays in the WebView's cookies.
 * Sign-in popups open as a layer over the page and close with it. The pages use the whole
 * screen at its own density; only the bar follows the app's scale ([geo]).
 */
@SuppressLint("SetJavaScriptEnabled")
class MuseWebPanel(
    context: Context,
    private val geo: ScreenGeometry = ScreenGeometry.current,
    private val onClose: () -> Unit,
) : FrameLayout(context) {
    private val bar = geo.px(44)
    private val pages = FrameLayout(context)
    private val stack = ArrayList<WebView>()
    private val titleView = TextView(context)

    init {
        setBackgroundColor(0xFF0E1222.toInt())
        isClickable = true
        addView(pages, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { topMargin = bar })
        fun button(text: String, action: () -> Unit) = TextView(context).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, geo.pxF(26f))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x1FFFFFFF) }
            setOnClickListener { action() }
        }
        addView(button("‹") { back() }, LayoutParams(geo.px(36), geo.px(36)).apply { leftMargin = geo.px(10); topMargin = geo.px(4) })
        titleView.apply {
            setTextColor(0xB3FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, geo.pxF(17f))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        // The title centred over the screen, the close button 10 from its right edge (914 at 960).
        val titleW = geo.px(600)
        addView(titleView, LayoutParams(titleW, bar).apply { leftMargin = (geo.widthPx - titleW) / 2 })
        addView(button("×") { onClose() }, LayoutParams(geo.px(36), geo.px(36)).apply {
            leftMargin = geo.widthPx - geo.px(10) - geo.px(36); topMargin = geo.px(4)
        })
        CookieManager.getInstance().setAcceptCookie(true)
    }

    val isOpen: Boolean get() = stack.isNotEmpty()

    fun open(url: String) {
        if (stack.isEmpty()) push(newWebView())
        while (stack.size > 1) pop()
        stack[0].loadUrl(url)
    }

    /** Closes a popup, steps back a page, or returns false when there is nothing to go back to. */
    fun back(): Boolean {
        val top = stack.lastOrNull() ?: return false
        return when {
            top.canGoBack() -> { top.goBack(); true }
            stack.size > 1 -> { pop(); true }
            else -> false
        }
    }

    /** Frees every page; the sign-in cookies are kept. */
    fun release() {
        while (stack.isNotEmpty()) pop()
        CookieManager.getInstance().flush()
    }

    private fun push(view: WebView) {
        stack.add(view)
        pages.addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun pop() {
        val view = stack.removeAt(stack.size - 1)
        pages.removeView(view)
        view.stopLoading()
        view.destroy()
    }

    private fun newWebView(): WebView = WebView(context).apply {
        setBackgroundColor(Color.WHITE)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION") databaseEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            allowFileAccess = false
            allowContentAccess = false
            // A plain Chrome user agent: some sign-in pages refuse ones marked as an in-app WebView.
            userAgentString = userAgentString.replace("; wv)", ")").replace(Regex("Version/\\S+ "), "")
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = object : WebViewClient() {
            // Pages go only to muse.ai and the sites its sign-in uses, over https. App links
            // (intent:, market:) would leave the kiosk, and other sites would make this a browser
            // holding the owner's sign-in. What a page loads inside itself is not limited here.
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean =
                !SpaceControls.mayNavigate(req.url.scheme, req.url.host)
            override fun onPageFinished(view: WebView, url: String) {
                if (view === stack.lastOrNull()) titleView.text = view.title?.takeIf { it.isNotBlank() } ?: android.net.Uri.parse(url).host
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                val child = newWebView()
                push(child)
                (resultMsg.obj as WebView.WebViewTransport).webView = child
                resultMsg.sendToTarget()
                return true
            }
            override fun onCloseWindow(window: WebView) {
                if (stack.size > 1 && stack.last() === window) pop()
            }
            // No camera or microphone for the web page; the device's own call handles voice.
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
            override fun onReceivedTitle(view: WebView, t: String?) {
                if (view === stack.lastOrNull() && !t.isNullOrBlank()) titleView.text = t
            }
        }
    }
}
