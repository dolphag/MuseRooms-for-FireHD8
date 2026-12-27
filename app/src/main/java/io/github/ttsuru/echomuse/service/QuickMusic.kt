package io.github.ttsuru.echomuse.service

import android.os.SystemClock

/**
 * "Hey Muse, next song": when the first thing said after the wake word is only a music
 * control, the device runs it and closes the call, so the conversation card never opens.
 * Muse hears the same words and may send the command too; [museMayRun] keeps it from
 * running twice.
 */
internal object QuickMusic {
    private val phrases: Map<String, String> = buildMap {
        for (w in listOf("次の曲", "次の曲に", "次の曲へ", "次", "次へ", "次に", "スキップ", "曲送り", "次の歌", "next", "nextsong", "skip", "ネクスト", "ネクストソング"))
            put(w, "media.next")
        for (w in listOf("前の曲", "前の曲に", "前の曲へ", "前", "前へ", "前に", "ひとつ前", "一つ前", "1つ前", "曲戻し", "戻して", "前の歌", "previous", "previoussong", "プレビアス"))
            put(w, "media.previous")
        for (w in listOf("最初から", "頭から", "今の曲最初から", "この曲最初から", "曲の最初から", "最初から再生", "restart", "リスタト"))
            put(w, "media.restart")
        for (w in listOf("音楽再生", "再生", "曲再生", "音楽かけて", "曲かけて", "音楽流して", "曲流して", "音楽", "再開", "音楽再開", "音楽つけて", "play", "playmusic", "resume", "プレイ", "プレイミュジック", "レジュム"))
            put(w, "media.play")
        for (w in listOf("音楽止めて", "曲止めて", "止めて", "とめて", "停止", "一時停止", "ストップ", "音楽停止", "音楽一時停止", "曲一時停止",
                "音楽ストップ", "曲ストップ", "音楽止める", "止める", "ポーズ", "pause", "stop", "stopmusic", "ストップミュジック"))
            put(w, "media.pause")
    }
    /** "Hey Muse, play music" with the wake word in the words: what follows it. Normalised, so ミューズ reads ミュズ. */
    internal fun stripWake(t: String): String {
        var s = t
        for (p in listOf("hey", "ヘイ", "へい")) if (s.startsWith(p)) { s = s.removePrefix(p); break }
        for (p in listOf("muse", "ミュズ", "みゅず")) if (s.startsWith(p)) return s.removePrefix(p)
        return t
    }

    private val tails = listOf("お願いします", "お願い", "ください", "にして", "して", "です", "ね", "よ")

    /** The music command [text] asks for on its own (次の曲, 前の曲にして, 音楽再生), or null. */
    fun match(text: String): String? {
        // "音楽を止めて", "次の曲を再生して": the particle を changes nothing here.
        var t = stripWake(EndWords.normalise(text)).replace("を", "")
        if (t.isEmpty()) return null
        phrases[t]?.let { return it }
        for (tail in tails) {
            if (t.length > tail.length && t.endsWith(tail)) {
                t = t.removeSuffix(tail)
                phrases[t]?.let { return it }
            }
        }
        return null
    }

    private val lock = Any()
    private var ranAt = 0L
    private var ranName: String? = null
    private var museAt = 0L
    private var museName: String? = null

    /**
     * Called before Muse's music command [name] runs. False when the device just ran the
     * same kind of change for the user's words, so Muse's copy is answered without acting.
     */
    fun museMayRun(name: String, now: Long = SystemClock.elapsedRealtime()): Boolean = synchronized(lock) {
        if (name == "media.now_playing" || name == "media.queue") return true
        if (ranName != null && now - ranAt < GUARD_MS) return false
        museAt = now
        museName = name
        true
    }

    /**
     * Called when the user's words matched [name]. False when Muse already ran it in this
     * call (since [callStartedAt]), so the device does not run it a second time.
     */
    fun deviceMayRun(name: String, callStartedAt: Long, now: Long = SystemClock.elapsedRealtime()): Boolean = synchronized(lock) {
        ranAt = now
        ranName = name
        !(museName == name && museAt >= callStartedAt)
    }

    internal fun resetForTest() = synchronized(lock) {
        ranAt = 0L; ranName = null; museAt = 0L; museName = null
    }

    /** How long after the device ran a command Muse's own music commands are ignored. */
    const val GUARD_MS = 6_000L
}
