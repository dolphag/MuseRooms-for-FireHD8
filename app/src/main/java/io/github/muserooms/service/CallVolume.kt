package io.github.muserooms.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log

/**
 * The music turned down while Muse talks, with Muse's voice as loud as the volume setting.
 *
 * Asking Android to duck the music does nothing on Android 11 for the phone's Bluetooth music
 * (it plays through AAudio, which ignores the system's ducking, and the Bluetooth app is then
 * not told to duck itself). So the music stream itself goes down for the call. Muse's voice and
 * the chimes play on the voice call stream instead ([VOICE_USAGE]), kept at the music's level, so
 * they stay as loud.
 */
object CallVolume {
    private const val TAG = "MuseRoomsVolume"
    /** What Muse's voice and the chimes play as: its own volume stream, apart from the music. */
    const val VOICE_USAGE = AudioAttributes.USAGE_VOICE_COMMUNICATION
    private const val VOICE_STREAM = AudioManager.STREAM_VOICE_CALL
    private const val MUSIC = AudioManager.STREAM_MUSIC
    /** The music's share of its level while Muse talks. */
    const val DUCK_PERCENT = 35
    /** A volume change the app made itself in this window is not shown on screen. */
    private const val SELF_CHANGE_MS = 600L
    /** Where the level before the call is kept, so a restart during a call still brings it back. */
    private const val PREFS = "call_volume"
    private const val KEY_SAVED = "saved"
    private const val KEY_DUCKED_TO = "ducked_to"

    /** The music's level before the call turned it down, while it is down; else null. */
    @Volatile private var saved: Int? = null
    /** The level the call set, to see whether someone changed it since. */
    @Volatile private var duckedTo = -1
    @Volatile private var selfChangeAt = 0L

    val ducked: Boolean get() = saved != null

    /** Whether a volume change just now was the app's own (ducking, restoring, keeping the voice in step). */
    fun selfChange(now: Long = SystemClock.elapsedRealtime()): Boolean = now - selfChangeAt < SELF_CHANGE_MS

    /** The music turned down for the call, at [percent] of [level], never to silence. */
    fun duckedIndex(level: Int, percent: Int = DUCK_PERCENT): Int =
        if (level <= 1) level else maxOf(1, (level * percent + 50) / 100)

    /** The voice stream's index for music at [music] of [musicMax], within [voiceMin]..[voiceMax]. */
    fun voiceIndexFor(music: Int, musicMax: Int, voiceMin: Int, voiceMax: Int): Int {
        if (musicMax <= 0) return voiceMax
        return ((music * voiceMax + musicMax / 2) / musicMax).coerceIn(voiceMin, voiceMax)
    }

    /**
     * After a restart during a call: the level to bring the music back to, or null. Only when the
     * music is still at the level the call set ([duckedTo]); someone else's change is kept.
     */
    fun recoveredIndex(current: Int, saved: Int, duckedTo: Int): Int? =
        if (saved >= 0 && current == duckedTo && saved != current) saved else null

    /** The app started: music a call left turned down (the app stopped before it ended) comes back. */
    fun recover(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val level = prefs.getInt(KEY_SAVED, -1)
        if (level < 0) return
        val to = prefs.getInt(KEY_DUCKED_TO, -1)
        prefs.edit().clear().apply()
        if (saved != null) return
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        val back = recoveredIndex(audio.getStreamVolume(MUSIC), level, to) ?: return
        selfChangeAt = SystemClock.elapsedRealtime()
        audio.setStreamVolume(MUSIC, back, 0)
        Log.i(TAG, "music back to its volume after a restart")
    }

    private fun remember(ctx: Context, level: Int?, to: Int) {
        val edit = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (level == null) edit.clear() else edit.putInt(KEY_SAVED, level).putInt(KEY_DUCKED_TO, to)
        edit.apply()
    }

    /** The music is muted because the owner is on the phone ([PhoneQuiet]); its level then reads as 0. */
    @Volatile internal var mutedForPhone = false

    /** The music's own level: the one before the call while it is turned down, or muted for the phone. */
    fun musicIndex(audio: AudioManager): Int =
        saved ?: (if (mutedForPhone) lastAudible(audio) else null) ?: audio.getStreamVolume(MUSIC)

    /** Android keeps the level from before the mute, but not in the public SDK. */
    private fun lastAudible(audio: AudioManager): Int? = runCatching {
        audio.javaClass.getMethod("getLastAudibleStreamVolume", Int::class.javaPrimitiveType).invoke(audio, MUSIC) as Int
    }.getOrNull()

    /** Sets the music's own level; while the call has it down, the level it comes back to. */
    fun setMusicIndex(ctx: Context, index: Int) {
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        val i = index.coerceIn(0, audio.getStreamMaxVolume(MUSIC))
        if (saved != null) { saved = i; remember(ctx, i, duckedTo) } else audio.setStreamVolume(MUSIC, i, 0)
        syncVoice(ctx)
    }

    /** The index in [min]..[max] whose loudness [db] is nearest to [target] dB; null when none is known. */
    fun nearestIndex(target: Float, min: Int, max: Int, db: (Int) -> Float): Int? =
        (min..max).map { it to db(it) }.filter { !it.second.isNaN() && !it.second.isInfinite() }
            .minByOrNull { kotlin.math.abs(it.second - target) }?.first

    /**
     * The voice stream's index for each level of the music, made once, at the app's start. While
     * something plays on the voice stream Android's answer for the music follows the voice's volume.
     */
    @Volatile private var voiceLevels: List<Int>? = null

    private fun voiceLevels(audio: AudioManager): List<Int> = voiceLevels ?: run {
        val vMin = audio.getStreamMinVolume(VOICE_STREAM)
        val vMax = audio.getStreamMaxVolume(VOICE_STREAM)
        val musicMax = audio.getStreamMaxVolume(MUSIC)
        val speaker = android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        (0..musicMax).map { music ->
            runCatching {
                val target = audio.getStreamVolumeDb(MUSIC, music, speaker)
                nearestIndex(target, vMin, vMax) { audio.getStreamVolumeDb(VOICE_STREAM, it, speaker) }
            }.getOrNull() ?: voiceIndexFor(music, musicMax, vMin, vMax)
        }.also { voiceLevels = it }
    }

    /** Muse's voice to the music's own level: as loud on the speaker, else at the same share of its range. */
    fun syncVoice(ctx: Context) {
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        val levels = voiceLevels(audio)
        val want = levels[musicIndex(audio).coerceIn(levels.indices)]
        if (audio.getStreamVolume(VOICE_STREAM) != want) runCatching { audio.setStreamVolume(VOICE_STREAM, want, 0) }
    }

    /** The phone's music plays during a call (from its start, or started during it): the music goes down. */
    fun duck(ctx: Context) {
        if (saved != null) return
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        syncVoice(ctx)
        val level = audio.getStreamVolume(MUSIC)
        val to = duckedIndex(level)
        if (to == level) return
        saved = level
        duckedTo = to
        remember(ctx, level, to)
        selfChangeAt = SystemClock.elapsedRealtime()
        audio.setStreamVolume(MUSIC, to, 0)
        Log.i(TAG, "music down for the call")
    }

    /** The call ended: the music back to its level, unless someone set another meanwhile. */
    fun restore(ctx: Context) {
        val level = saved ?: return
        saved = null
        remember(ctx, null, -1)
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        if (audio.getStreamVolume(MUSIC) == duckedTo) {
            selfChangeAt = SystemClock.elapsedRealtime()
            audio.setStreamVolume(MUSIC, level, 0)
        }
        duckedTo = -1
        syncVoice(ctx)
        Log.i(TAG, "music back to its volume")
    }

    /** A volume key while the call has the music down: moves the level it comes back to. */
    fun step(ctx: Context, up: Boolean): Boolean {
        val level = saved ?: return false
        setMusicIndex(ctx, level + if (up) 1 else -1)
        return true
    }
}
