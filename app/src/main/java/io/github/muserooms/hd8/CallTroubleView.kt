package io.github.muserooms.hd8

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import io.github.muserooms.R
import io.github.muserooms.screen.ScreenGeometry
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** [CallTrouble] の知らせを、ほかの画面部品に頼らず一番上に出す。タップするか、しばらくすると消える。 */
internal class CallTroubleView(context: Context) : TextView(context) {
    private var job: Job? = null

    init {
        val geo = ScreenGeometry.current
        setTextSize(TypedValue.COMPLEX_UNIT_PX, geo.pxF(24f))
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setLineSpacing(0f, 1.2f)
        setPadding(geo.px(28), geo.px(18), geo.px(28), geo.px(18))
        background = GradientDrawable().apply {
            setColor(0xF21C1F26.toInt())
            cornerRadius = geo.pxF(24f)
            setStroke(geo.px(2), 0xFFFFC857.toInt())
        }
        elevation = geo.pxF(12f)
        visibility = View.GONE
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
        setOnClickListener { CallTrouble.dismiss() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        job = MainScope().launch {
            CallTrouble.notice.collectLatest { notice ->
                visibility = if (notice == null) View.GONE else View.VISIBLE
                if (notice == null) return@collectLatest
                setText(textOf(notice.kind))
                delay(SHOW_MS)
                CallTrouble.dismiss()
            }
        }
    }

    override fun onDetachedFromWindow() {
        job?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val SHOW_MS = 20_000L

        fun textOf(kind: CallTrouble.Kind): Int = when (kind) {
            CallTrouble.Kind.LIMIT -> R.string.hd8_call_limit
            CallTrouble.Kind.REFUSED -> R.string.hd8_call_refused
            CallTrouble.Kind.NO_REPLY -> R.string.hd8_call_no_reply
            CallTrouble.Kind.WAITING -> R.string.hd8_call_waiting
            CallTrouble.Kind.NOT_CONNECTED -> R.string.hd8_call_not_connected
            CallTrouble.Kind.LOST -> R.string.hd8_call_lost
        }

        fun attach(root: FrameLayout) {
            val geo = ScreenGeometry.current
            root.addView(CallTroubleView(root.context), FrameLayout.LayoutParams(
                geo.px(680), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            ).apply { topMargin = geo.px(84) })
        }
    }
}
