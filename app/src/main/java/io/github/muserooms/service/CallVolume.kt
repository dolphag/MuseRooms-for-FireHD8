package io.github.muserooms.service

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * The music turned down while Muse talks, with Muse's voice as loud as the volume setting.
 *
 * Asking Android to duck the music does nothing on Android 11 for the phone's Bluetooth music
 * (it plays through AAudio, which ignores the system's ducking, and the Bluetooth app is then
 * not told to duck itself). So the music stream itself goes down for the call. Muse's voice and
 * the chimes play on the voice call stream instead ([VoiceOutput]), kept at the music's level, so
 * they stay as loud.
 */
object CallVolume {
    private const val TAG = "MuseRoomsVolume"
    private const val VOICE_STREAM = AudioManager.STREAM_VOICE_CALL
    private const val MUSIC = AudioManager.STREAM_MUSIC
    /** The most of its level the music keeps while Muse talks. */
    const val DUCK_PERCENT = 35
    /** How far under Muse's voice the music goes, at least. Songs are made much louder than speech, so an even level drowns it. */
    const val UNDER_VOICE_DB = 18f
    /** A volume change the app made itself in this window is not shown on screen. */
    private const val SELF_CHANGE_MS = 600L
    /** Where the level before the call is kept, so a restart during a call still brings it back. */
    private const val PREFS = "call_volume"
    private const val KEY_SAVED = "saved"
    private const val KEY_DUCKED_TO = "ducked_to"
    /** The same for music that is fading out. */
    private const val KEY_FADED_FROM = "faded_from"

    /** The music's level before the call turned it down, while it is down; else null. */
    @Volatile private var saved: Int? = null
    /** The level the call set, to see whether someone changed it since. */
    @Volatile private var duckedTo = -1
    @Volatile private var selfChangeAt = 0L

    val ducked: Boolean get() = saved != null

    /** Whether a volume change just now was the app's own (ducking, restoring, keeping the voice in step). */
    fun selfChange(now: Long = SystemClock.elapsedRealtime()): Boolean = now - selfChangeAt < SELF_CHANGE_MS

    /**
     * The music turned down for the call from [level]: [UNDER_VOICE_DB] under the voice at [voiceDb], and no more than
     * [DUCK_PERCENT] of its level, never to silence. The steps at the low end are large, so a share alone left the music
     * too near to the voice there. [musicDb] is the music's loudness at each level; without it the share alone counts.
     */
    fun duckedIndex(level: Int, voiceDb: Float? = null, musicDb: List<Float?> = emptyList()): Int {
        if (level <= 1) return level
        val share = maxOf(1, (level * DUCK_PERCENT + 50) / 100)
        if (voiceDb == null || musicDb.size <= share) return share
        return (share downTo 1).firstOrNull { i -> musicDb[i].let { it == null || it <= voiceDb - UNDER_VOICE_DB } } ?: 1
    }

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
        val faded = prefs.getInt(KEY_FADED_FROM, -1)
        if (faded > 0) {
            prefs.edit().remove(KEY_FADED_FROM).apply()
            ctx.getSystemService(AudioManager::class.java)?.setStreamVolume(MUSIC, faded, 0)
        }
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
        if (level == null) edit.remove(KEY_SAVED).remove(KEY_DUCKED_TO) else edit.putInt(KEY_SAVED, level).putInt(KEY_DUCKED_TO, to)
        edit.apply()
    }

    /** The music is muted because the owner is on the phone ([PhoneQuiet]); its level then reads as 0. */
    @Volatile internal var mutedForPhone = false

    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var fade: MusicFade? = null

    /** The music stream's level, or the one it comes back to while it fades out. */
    private fun level(audio: AudioManager): Int = fade?.level ?: audio.getStreamVolume(MUSIC)

    private fun setLevel(audio: AudioManager, index: Int) {
        val f = fade
        if (f?.level != null) f.level = index else audio.setStreamVolume(MUSIC, index, 0)
    }

    /** Fades the music out, then runs [stop], which stops the player; [playing] tells when it did. */
    fun fadeOut(ctx: Context, playing: () -> Boolean, stop: () -> Unit) {
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return stop()
        main.post {
            val f = fade ?: MusicFade({ audio.getStreamVolume(MUSIC) }, { index ->
                selfChangeAt = SystemClock.elapsedRealtime()
                audio.setStreamVolume(MUSIC, index, 0)
                // A restart in the middle must not leave the music silent.
                val edit = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                fade?.level?.let { edit.putInt(KEY_FADED_FROM, it) } ?: edit.remove(KEY_FADED_FROM)
                edit.apply()
            }, { ms, step -> main.postDelayed(step, ms) }).also { fade = it }
            f.out(playing, stop)
        }
    }

    /** The music plays again: no fade may stop it or keep it down. */
    fun cancelFade() { main.post { fade?.cancel() } }

    /** Ends a fade at once, with the player stopped and the level back. On the main thread. */
    fun finishFade() { fade?.finish() }

    /** The music's own level: the one before the call while it is turned down, or muted for the phone. */
    fun musicIndex(audio: AudioManager): Int =
        saved ?: (if (mutedForPhone) lastAudible(audio) else null) ?: level(audio)

    /** Android keeps the level from before the mute, but not in the public SDK. */
    private fun lastAudible(audio: AudioManager): Int? = runCatching {
        audio.javaClass.getMethod("getLastAudibleStreamVolume", Int::class.javaPrimitiveType).invoke(audio, MUSIC) as Int
    }.getOrNull()

    /** Sets the music's own level; while the call has it down, the level it comes back to. */
    fun setMusicIndex(ctx: Context, index: Int) {
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        val i = index.coerceIn(0, audio.getStreamMaxVolume(MUSIC))
        if (saved != null) { saved = i; remember(ctx, i, duckedTo) } else setLevel(audio, i)
        syncVoice(ctx)
    }

    /** The index in [min]..[max] whose loudness [db] is nearest to [target] dB; null when none is known. */
    fun nearestIndex(target: Float, min: Int, max: Int, db: (Int) -> Float): Int? =
        (min..max).map { it to db(it) }.filter { !it.second.isNaN() && !it.second.isInfinite() }
            .minByOrNull { kotlin.math.abs(it.second - target) }?.first

    /** For each level of the music: its loudness on the speaker, the voice stream's index for it, and the voice's loudness there. */
    private class Levels(val musicDb: List<Float?>, val voice: List<Int>, val voiceDb: List<Float?>)

    /**
     * Made once, at the app's start. While something plays on the voice stream Android's answer for the music follows
     * the voice's volume.
     */
    @Volatile private var levels: Levels? = null

    private fun levels(audio: AudioManager): Levels = levels ?: run {
        val vMin = audio.getStreamMinVolume(VOICE_STREAM)
        val vMax = audio.getStreamMaxVolume(VOICE_STREAM)
        val musicMax = audio.getStreamMaxVolume(MUSIC)
        fun db(stream: Int, index: Int): Float? = runCatching {
            audio.getStreamVolumeDb(stream, index, android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        }.getOrNull()?.takeUnless { it.isNaN() }
        val musicDb = (0..musicMax).map { db(MUSIC, it) }
        val voice = musicDb.mapIndexed { music, target ->
            target?.let { t -> nearestIndex(t, vMin, vMax) { db(VOICE_STREAM, it) ?: Float.NaN } } ?: voiceIndexFor(music, musicMax, vMin, vMax)
        }
        Levels(musicDb, voice, voice.map { db(VOICE_STREAM, it) }).also { levels = it }
    }

    /** Muse's voice to the music's own level: as loud on the speaker, else at the same share of its range. */
    fun syncVoice(ctx: Context) {
        if (!VoiceOutput.apart) return
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        val voice = levels(audio).voice
        val want = voice[musicIndex(audio).coerceIn(voice.indices)]
        if (audio.getStreamVolume(VOICE_STREAM) != want) runCatching { audio.setStreamVolume(VOICE_STREAM, want, 0) }
    }

    /** The phone's music plays during a call (from its start, or started during it): the music goes down. */
    fun duck(ctx: Context) {
        // Together with the music, Muse would go down too.
        if (saved != null || !VoiceOutput.apart) return
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        syncVoice(ctx)
        val level = level(audio)
        val to = levels(audio).run { duckedIndex(level, voiceDb.getOrNull(level), musicDb) }
        if (to == level) return
        saved = level
        duckedTo = to
        remember(ctx, level, to)
        selfChangeAt = SystemClock.elapsedRealtime()
        setLevel(audio, to)
        Log.i(TAG, "music down for the call: $level to $to")
    }

    /** The call ended: the music back to its level, unless someone set another meanwhile. */
    fun restore(ctx: Context) {
        val level = saved ?: return
        saved = null
        remember(ctx, null, -1)
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        if (level(audio) == duckedTo) {
            selfChangeAt = SystemClock.elapsedRealtime()
            setLevel(audio, level)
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
