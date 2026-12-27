package io.github.muserooms.ui

/** How long the red frame shows when an error appears. */
internal const val ERROR_FRAME_MS = 8_000L

/** A call started from the talk card within this long turns that card into the call's card in place. */
internal const val TALK_FLIP_MS = 5_000L

internal fun talkFlipDue(tappedMs: Long, nowMs: Long): Boolean = tappedMs != 0L && nowMs - tappedMs < TALK_FLIP_MS

/**
 * The part of a [sw]x[sh] scene snapshot behind a card at [x],[y] (size [w]x[h]) on a room of
 * [roomW]x[roomH], clamped to the snapshot; null when the card is off the room.
 */
internal data class GlassBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

internal fun glassBox(x: Int, y: Int, w: Float, h: Float, roomW: Int, roomH: Int, sw: Int, sh: Int): GlassBox? {
    val l = (x * sw / roomW.toFloat()).toInt().coerceIn(0, sw)
    val t = (y * sh / roomH.toFloat()).toInt().coerceIn(0, sh)
    val r = ((x + w) * sw / roomW).toInt().coerceIn(0, sw)
    val b = ((y + h) * sh / roomH).toInt().coerceIn(0, sh)
    return if (r - l < 1 || b - t < 1) null else GlassBox(l, t, r, b)
}

/** The red frame shows for an error only in its first [ERROR_FRAME_MS]. */
internal fun errorFrameShows(hasError: Boolean, sinceMs: Long, nowMs: Long): Boolean =
    hasError && nowMs - sinceMs < ERROR_FRAME_MS

/** The clock turns deep ink above this brightness behind it, and white again below [INK_WHITE_AT]. */
internal const val INK_DARK_AT = 0.75f
internal const val INK_WHITE_AT = 0.62f

/**
 * Whether the clock should be deep ink over a wall of brightness [luma] (0 to 1). A [fresh] room
 * decides from its brightness alone; after that the ink only changes past a margin, so it does not
 * flicker between the two. [dark] is the ink now.
 */
internal fun chromeInkDark(luma: Float, fresh: Boolean, dark: Boolean): Boolean = when {
    fresh -> luma > INK_DARK_AT
    !dark -> luma > INK_DARK_AT
    else -> luma >= INK_WHITE_AT
}
