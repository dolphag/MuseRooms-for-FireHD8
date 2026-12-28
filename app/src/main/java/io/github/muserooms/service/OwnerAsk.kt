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

    /**
     * A yes to Muse's call: a yes word, and nothing that puts it off. "いいよ、どうした？" is a yes;
     * "うん、ちょっと待って", "はい、今忙しい" and "いいよって言いたいけど" are not.
     */
    internal fun clearYes(said: String): Boolean {
        val t = said.filterNot { it.isWhitespace() || it in "、。,.!！?？「」~〜" }.lowercase()
        if (t.isEmpty() || t.length > 20) return false
        if (t == "no" || DENY_WORDS.any { it in t } || NOT_NOW_WORDS.any { it in t }) return false
        return YES_WORDS.any { it in t }
    }

    private val YES_WORDS = listOf("いいよ", "いいですよ", "いいね", "オッケー", "どうぞ", "お願い", "大丈夫", "うん", "はい",
        "okay", "yeah", "sure", "yes", "ok")
    /** Words that put the yes off: wait, busy, later, but. */
    private val NOT_NOW_WORDS = listOf("待って", "まって", "忙し", "いそがし", "ちょっと", "無理", "むり", "あとで", "後で",
        "今度", "また", "けど", "でも", "ない", "later", "wait", "busy", "but", "not")

    private val DENY_WORDS = listOf("拒否", "だめ", "ダメ", "駄目", "いいえ", "ううん", "いや", "嫌", "やめ", "しない",
        "読まないで", "見ないで", "断", "deny", "don't", "ノー", "結構")
    private val ALWAYS_WORDS = listOf("今後", "いつも", "常に", "ずっと", "次から", "これから", "always")
    private val ONCE_WORDS = listOf("許可", "いいよ", "いいですよ", "オッケー", "ok", "はい", "どうぞ",
        "読んで", "お願い", "うん", "yes", "allow")
}
