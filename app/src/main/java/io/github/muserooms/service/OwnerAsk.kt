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
     * A clear yes to Muse's "今いい？", and nothing else: once the yes words and fillers are taken
     * out, nothing may be left ("うん、ちょっと待って" and "はい、今忙しい" are not a yes).
     */
    internal fun clearYes(said: String): Boolean {
        var t = said.filterNot { it.isWhitespace() || it in "、。,.!！?？「」~〜" }.lowercase()
        if (t.isEmpty() || t.length > 16) return false
        if (DENY_WORDS.any { it in t }) return false
        var found = false
        for (w in YES_WORDS) if (w in t) { found = true; t = t.replace(w, "") }
        for (w in YES_FILLERS) t = t.replace(w, "")
        return found && t.isEmpty()
    }

    /** Longest first, so "いいですよ" goes before "いい". */
    private val YES_WORDS = listOf("いいですよ", "大丈夫だよ", "大丈夫です", "オッケー", "どうぞ", "お願い", "いいよ", "いいね",
        "大丈夫", "うん", "はい", "okay", "yeah", "sure", "yes", "ok").sortedByDescending { it.length }
    private val YES_FILLERS = listOf("ヘイミューズ", "heymuse", "もちろん", "全然", "じゃあ", "します", "です", "ええ", "あ", "よ", "ね", "ー")

    private val DENY_WORDS = listOf("拒否", "だめ", "ダメ", "駄目", "いいえ", "ううん", "いや", "嫌", "やめ", "しない",
        "読まないで", "見ないで", "断", "deny", "don't", "ノー", "結構")
    private val ALWAYS_WORDS = listOf("今後", "いつも", "常に", "ずっと", "次から", "これから", "always")
    private val ONCE_WORDS = listOf("許可", "いいよ", "いいですよ", "オッケー", "ok", "はい", "どうぞ",
        "読んで", "お願い", "うん", "yes", "allow")
}
