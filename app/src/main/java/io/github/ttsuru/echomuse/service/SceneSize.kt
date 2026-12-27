package io.github.ttsuru.echomuse.service

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/**
 * The size Muse makes the room's videos and pictures at: full (the scene's own size) or half,
 * which the device scales up to fill the screen. Half costs Muse far less of its generation
 * allowance, so more remakes fit.
 */
object SceneSize {
    private const val PREFS = "room"
    private const val KEY = "half_size"

    private val _half = MutableStateFlow(false)
    val half: StateFlow<Boolean> = _half

    fun load(ctx: Context) {
        _half.value = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
    }

    fun set(ctx: Context, half: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, half).apply()
        _half.value = half
    }

    /** Scale from the scene's full size to the size Muse makes. */
    fun factor(half: Boolean = _half.value): Float = if (half) 0.5f else 1f

    /** A full-size scene length at the size Muse makes. */
    fun px(v: Int, half: Boolean = _half.value): Int = (v * factor(half)).roundToInt()

    /** A full-size frame side at the size Muse makes, kept even for the video encoder. */
    fun even(v: Int, half: Boolean = _half.value): Int = if (half) ((v / 2f / 2f).roundToInt() * 2) else v
}
