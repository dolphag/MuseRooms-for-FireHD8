package io.github.muserooms.service

/**
 * The owner's answer to a question on the screen (Muse reading the iPhone's notices, a widget
 * reaching a host): no, yes this time, or yes from now on. While a question shows, words said in
 * the conversation answer it too ([answerByVoice]).
 */
object OwnerAsk {
    enum class Answer { ONCE, ALWAYS, DENY }

    /** The question on screen, which takes an answer said aloud; null when none shows. */
    @Volatile var voiceTarget: ((Answer) -> Unit)? = null

    /** An answer said in the conversation while a question shows; true if it was one. */
    fun answerByVoice(said: String): Boolean {
        val target = voiceTarget ?: return false
        val answer = voiceAnswer(said) ?: return false
        android.os.Handler(android.os.Looper.getMainLooper()).post { target(answer) }
        return true
    }

    /** What the owner's words answer, or null if they are about something else. */
    internal fun voiceAnswer(said: String): Answer? {
        val t = said.filterNot { it.isWhitespace() || it in "、。,.!！?？「」" }.lowercase()
        if (t.isEmpty() || t.length > 24) return null
        if (t == "no" || t.startsWith("no,") || DENY_WORDS.any { it in t }) return Answer.DENY
        if (ALWAYS_WORDS.any { it in t }) return Answer.ALWAYS
        if (ONCE_WORDS.any { it in t }) return Answer.ONCE
        return null
    }

    /** A clear yes to Muse's "今いい？", and nothing else: no "but later", no other request. */
    internal fun clearYes(said: String): Boolean {
        val t = said.filterNot { it.isWhitespace() || it in "、。,.!！?？「」" }.lowercase()
            .replace("ヘイミューズ", "").replace("heymuse", "")
        if (t.isEmpty() || t.length > 16) return false
        if (t == "no" || DENY_WORDS.any { it in t } || LATER_WORDS.any { it in t } || "ない" in t) return false
        return YES_WORDS.any { it in t }
    }

    private val LATER_WORDS = listOf("あとで", "後で", "今度", "また", "later")
    private val YES_WORDS = listOf("いいよ", "いいですよ", "いいね", "うん", "はい", "どうぞ", "オッケー", "ok",
        "大丈夫", "お願い", "聞く", "見る", "yes", "sure")

    private val DENY_WORDS = listOf("拒否", "だめ", "ダメ", "駄目", "いいえ", "ううん", "いや", "嫌", "やめ", "しない",
        "読まないで", "見ないで", "断", "deny", "don't", "ノー", "結構")
    private val ALWAYS_WORDS = listOf("今後", "いつも", "常に", "ずっと", "次から", "これから", "always")
    private val ONCE_WORDS = listOf("許可", "いいよ", "いいですよ", "オッケー", "ok", "はい", "どうぞ",
        "読んで", "お願い", "うん", "yes", "allow")
}
