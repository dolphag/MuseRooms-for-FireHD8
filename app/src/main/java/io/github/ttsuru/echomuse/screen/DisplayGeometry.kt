package io.github.ttsuru.echomuse.screen

import android.content.Context
import android.view.WindowManager

/**
 * Reads this device's screen into [ScreenGeometry.current] and returns it. The app runs full
 * screen with no system bars, so the largest window is the whole screen. If the screen cannot
 * be read, the geometry stays as it was (the Echo Show 5's at first).
 */
fun readScreenGeometry(context: Context): ScreenGeometry {
    val read = runCatching {
        val bounds = context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds
        if (bounds == null || bounds.width() <= 0 || bounds.height() <= 0) null
        else ScreenGeometry.landscape(bounds.width(), bounds.height(), context.resources.displayMetrics.density)
    }.getOrNull()
    if (read != null) ScreenGeometry.current = read
    return ScreenGeometry.current
}
