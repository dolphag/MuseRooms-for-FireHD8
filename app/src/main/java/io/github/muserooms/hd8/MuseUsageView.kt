package io.github.muserooms.hd8

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.widget.FrameLayout
import io.github.muserooms.R
import io.github.muserooms.screen.ScreenGeometry
import io.github.muserooms.service.DeviceProfile
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** 待機画面のロゴの真下に出す、[MuseUsage] の小さなドーナツグラフ。 */
internal class MuseUsageView(context: Context) : View(context) {
    private val geo = ScreenGeometry.current
    private val stroke = geo.pxF(2.5f)
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x59141822.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
    }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    }
    private var percent = 0
    private var job: Job? = null

    init { visibility = GONE }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        job = MainScope().launch {
            MuseUsage.usage.combine(home, ::Pair).collectLatest { (usage, atHome) ->
                // 新しい値が届かなくても、古くなったら隠す。
                while (true) {
                    val shown = usage?.takeIf { atHome && it.isFresh(System.currentTimeMillis()) }
                    visibility = if (shown == null) GONE else VISIBLE
                    if (shown == null) break
                    percent = shown.percent
                    contentDescription = context.getString(R.string.hd8_usage, percent)
                    invalidate()
                    delay(CHECK_MS)
                }
            }
        }
    }

    override fun onDetachedFromWindow() {
        job?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val c = width / 2f
        val r = c - stroke / 2f
        canvas.drawCircle(c, c, c, disc)
        ring.color = 0x40FFFFFF
        canvas.drawCircle(c, c, r, ring)
        ring.color = colorOf(percent)
        if (percent > 0) canvas.drawArc(c - r, c - r, c + r, c + r, -90f, percent * 3.6f, false, ring)
        words.textSize = geo.pxF(if (percent == 100) 9f else 10f)
        canvas.drawText("$percent%", c, c - (words.ascent() + words.descent()) / 2f, words)
    }

    companion object {
        private const val CHECK_MS = 60_000L
        /** ロゴより目立たない大きさ。縦いっぱいのウィジェットの上端にも触れない。 */
        const val SIZE = 32
        /** 円の中心を、時計の下の日付の行の中心（99）に合わせる。 */
        const val TOP = 99 - SIZE / 2

        private val home = MutableStateFlow(false)

        /** 待機画面でロゴが出ているときだけ見せる。 */
        fun atHome(shown: Boolean) { home.value = shown }

        /** 残りが少なくなると、黄、赤に変わる。 */
        fun colorOf(percent: Int): Int = when {
            percent >= 95 -> 0xFFFF5A5F.toInt()
            percent >= 80 -> 0xFFFFC857.toInt()
            else -> 0xFF4D9BFF.toInt()
        }

        fun attach(root: FrameLayout) {
            if (DeviceProfile.current.isEchoShow) return
            MuseUsage.load(root.context)
            val geo = ScreenGeometry.current
            val mark = geo.mark
            root.addView(MuseUsageView(root.context), FrameLayout.LayoutParams(geo.px(SIZE), geo.px(SIZE)).apply {
                leftMargin = geo.px(mark.x + (mark.w - SIZE) / 2)
                topMargin = geo.px(TOP)
            })
        }
    }
}
