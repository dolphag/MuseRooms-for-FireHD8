package io.github.muserooms.ui

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import io.github.muserooms.R

/**
 * The card for a call, the iPhone's or Muse's: an icon, who it is, and round buttons with their names,
 * all centred. Clear, like the talk card: the window behind it is the activity's. Taps stop on it.
 * [show] fills it; coming and going is the activity's part.
 */
@SuppressLint("ViewConstructor")
internal class CallCard(
    context: Context,
    private val w: Int,
    private val h: Int,
    private val museMark: Bitmap,
    close: View,
    private val onAction: (CallAction) -> Unit,
) : FrameLayout(context) {
    private var look: CallLook? = null
    private val textW = w - 2 * MARGIN
    private var blockTop = 0
    // Two soft rings spread out from the icon in turn, like a phone ringing.
    private val pulses = List(2) { View(context).apply { background = circle(GREEN); alpha = 0f } }
    private val icon = ImageView(context).apply {
        background = circle(GREEN)
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(ICON / 4, ICON / 4, ICON / 4, ICON / 4)
    }
    private val name = line(NAME_SIZE).apply { typeface = Typeface.DEFAULT_BOLD }
    private val number = line(NUMBER_SIZE)
    private val sub = line(SUB_SIZE).apply { setTextColor(0xB3FFFFFF.toInt()) }
    private val buttons = List(3) { RoundButton() }
    private val closeButton = close

    init {
        isClickable = true
        (pulses + icon).forEach { put(it, (w - ICON) / 2, 0, ICON, ICON) }
        put(name, MARGIN, 0, textW, NAME_H)
        put(number, MARGIN, 0, textW, NUMBER_H)
        put(sub, MARGIN, 0, textW, SUB_H)
        put(close, w - 16 - 48, 16, 48, 48)
    }

    fun show(next: CallLook) {
        val before = look
        if (next == before) return
        look = next
        if (name.text != next.name) name.fit(next.name, NAME_SIZE)
        if (number.text != next.number) number.fit(next.number, NUMBER_SIZE)
        number.visibility = if (next.number.isEmpty()) GONE else VISIBLE
        if (sub.text != next.sub) sub.text = next.sub
        closeButton.visibility = if (next.closes) VISIBLE else GONE
        if (next.icon != before?.icon) showIcon(next.icon)
        if (next.buttons != before?.buttons || next.number.isEmpty() != before.number.isEmpty())
            arrange(next, before != null && isShown)
    }

    private fun showIcon(kind: CallLook.Icon) {
        val color = when (kind) {
            CallLook.Icon.RINGING, CallLook.Icon.TALKING -> GREEN
            CallLook.Icon.ENDED -> GREY
            CallLook.Icon.MUSE -> BLUE
        }
        (pulses + icon).forEach { (it.background as GradientDrawable).setColor(color) }
        when (kind) {
            CallLook.Icon.RINGING, CallLook.Icon.TALKING -> icon.setImageResource(R.drawable.ic_answer)
            CallLook.Icon.ENDED -> icon.setImageResource(R.drawable.ic_hangup)
            CallLook.Icon.MUSE -> icon.setImageBitmap(museMark)
        }
        pulse(isShown && kind.rings)
    }

    /** Stacks what [look] has from the icon down to the buttons, centred as one block. */
    private fun arrange(look: CallLook, moving: Boolean) {
        val hasNumber = look.number.isNotEmpty()
        val nameTop = ICON + if (hasNumber) NAME_GAP_NUMBER else NAME_GAP
        val numberTop = nameTop + NAME_H + NUMBER_GAP
        val subTop = (if (hasNumber) numberTop + NUMBER_H else nameTop + NAME_H) + SUB_GAP
        val buttonsTop = subTop + SUB_H + BUTTONS_GAP
        val height = if (look.buttons.isEmpty()) subTop + SUB_H else buttonsTop + BUTTON + LABEL_GAP + LABEL_H
        val top = (h - height) / 2
        val moved = top - blockTop
        blockTop = top
        val places = (pulses + icon).map { it to 0 } + listOf(name to nameTop, number to numberTop, sub to subTop)
        places.forEach { (view, y) ->
            val to = (top + y).toFloat()
            view.animate().cancel()
            // The icon's own start delay is from [arrive]: all of them set off together.
            if (moving) view.animate().translationY(to).setDuration(MOVE_MS).setStartDelay(0L).setInterpolator(DecelerateInterpolator(1.6f)).start()
            else view.translationY = to
        }
        icon.scaleX = 1f; icon.scaleY = 1f
        val first = w / 2 - (look.buttons.size - 1) * BUTTONS_APART / 2
        buttons.forEachIndexed { i, b -> b.show(look.buttons.getOrNull(i), first + i * BUTTONS_APART, top + buttonsTop, if (moving) moved else null) }
    }

    /** The card comes in: the icon springs up, and rings if it is a call coming in. */
    fun arrive(delayMs: Long) {
        icon.scaleX = 0.6f; icon.scaleY = 0.6f
        icon.animate().scaleX(1f).scaleY(1f).setDuration(520L).setStartDelay(delayMs).setInterpolator(OvershootInterpolator(2f)).start()
        pulse(look?.icon?.rings == true)
    }

    /** The card is away, or the screen is: nothing moves. */
    fun rest() = pulse(false)

    private val CallLook.Icon.rings get() = this == CallLook.Icon.RINGING || this == CallLook.Icon.MUSE

    private fun pulse(on: Boolean) = pulses.forEachIndexed { i, v ->
        (v.tag as? Animator)?.cancel()
        v.tag = null
        v.alpha = 0f
        if (!on) return@forEachIndexed
        v.tag = ObjectAnimator.ofPropertyValuesHolder(v,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, PULSE_SCALE),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, PULSE_SCALE),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.45f, 0f)).apply {
            duration = PULSE_MS
            startDelay = i * PULSE_MS / 2
            repeatCount = ValueAnimator.INFINITE
            interpolator = DecelerateInterpolator(1.4f)
            start()
        }
    }

    /** One place in the row of buttons: a round button with its name under it. */
    @SuppressLint("ClickableViewAccessibility")
    private inner class RoundButton {
        private val round = View(context)
        private val label = line(LABEL_SIZE).apply {
            setTextColor(0xD9FFFFFF.toInt())
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO  // the button says it
        }

        init {
            put(round, 0, 0, BUTTON, BUTTON)
            put(label, 0, 0, BUTTONS_APART - 4, LABEL_H)
            round.setOnTouchListener { v, e ->
                val scale = if (e.actionMasked == MotionEvent.ACTION_DOWN) 0.92f else if (e.actionMasked == MotionEvent.ACTION_MOVE) return@setOnTouchListener false else 1f
                if (v.isEnabled) v.animate().scaleX(scale).scaleY(scale).setDuration(120L).withEndAction(null).start()
                false
            }
        }

        /** Without a [button] it fades away, moving with the rest of the card ([moved]), or goes at once. */
        fun show(button: CallLook.Button?, centre: Int, y: Int, moved: Int?) {
            round.isEnabled = button != null
            listOf(round, label).forEach { v ->
                v.animate().cancel()
                v.scaleX = 1f; v.scaleY = 1f
                if (button == null && moved != null && v.visibility == VISIBLE) {
                    v.animate().alpha(0f).translationYBy(moved.toFloat()).setDuration(MOVE_MS).setInterpolator(DecelerateInterpolator(1.6f)).withEndAction { v.visibility = GONE }.start()
                } else {
                    v.alpha = 1f
                    v.visibility = if (button == null) GONE else VISIBLE
                }
            }
            if (button == null) return
            val lit = button.tone == CallLook.Tone.LIT
            round.background = circle(when (button.tone) {
                CallLook.Tone.GREEN -> GREEN
                CallLook.Tone.RED -> RED
                CallLook.Tone.PLAIN -> PLAIN
                CallLook.Tone.LIT -> Color.WHITE
            })
            val inset = if (button.icon == R.drawable.ic_hangup) 14 else 18
            round.foreground = InsetDrawable(image(button.icon, if (lit) DARK else Color.WHITE), inset)
            val name = context.getString(button.label)
            round.contentDescription = name
            round.isSelected = lit
            round.setOnClickListener { onAction(button.action) }
            label.text = name
            round.x = centre - BUTTON / 2f
            round.y = y.toFloat()
            label.x = centre - (BUTTONS_APART - 4) / 2f
            label.y = (y + BUTTON + LABEL_GAP).toFloat()
        }
    }

    /** All of [text] in one line: smaller when it is long, so that no digit of a number is cut off. */
    private fun TextView.fit(text: String, size: Int) {
        var px = size
        do setTextSize(TypedValue.COMPLEX_UNIT_PX, px.toFloat()) while (paint.measureText(text) > textW && --px >= MIN_SIZE)
        this.text = text
    }

    private fun put(view: View, x: Int, y: Int, width: Int, height: Int) =
        addView(view, LayoutParams(width, height).apply { leftMargin = x; topMargin = y })

    private fun line(size: Int) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size.toFloat())
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun circle(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    private fun image(id: Int, color: Int): Drawable = context.getDrawable(id)!!.mutate().apply { setTint(color) }

    private companion object {
        val GREEN = 0xFF34C759.toInt()
        val RED = 0xD9F2555A.toInt()
        val BLUE = 0xFF1A6EF0.toInt()
        val GREY = 0x40FFFFFF
        val PLAIN = 0x2EFFFFFF
        val DARK = 0xFF2A2A30.toInt()
        const val MARGIN = 28
        const val ICON = 96
        const val NAME_GAP = 40
        /** With a number the card is fuller. */
        const val NAME_GAP_NUMBER = 26
        const val NAME_SIZE = 36
        const val NAME_H = 44
        const val NUMBER_GAP = 6
        const val NUMBER_SIZE = 26
        const val NUMBER_H = 34
        const val MIN_SIZE = 18
        const val SUB_GAP = 10
        const val SUB_SIZE = 18
        const val SUB_H = 26
        const val BUTTONS_GAP = 28
        const val BUTTON = 64
        /** From the middle of one button to the next. */
        const val BUTTONS_APART = 136
        const val LABEL_GAP = 8
        const val LABEL_SIZE = 16
        const val LABEL_H = 22
        const val MOVE_MS = 260L
        const val PULSE_MS = 2_000L
        /** As far as the card's top edge. */
        const val PULSE_SCALE = 1.75f
    }
}
