package jp.nuits.echomuse.service

/**
 * Words that, said on their own as the first thing after the wake word, mean "never mind":
 * the call ends at once and the conversation card never opens.
 */
internal object EndWords {
    private val words = setOf(
        "終わり", "おわり", "終わって", "終わりで", "終了", "しゅうりょう", "もういい", "もういいよ", "大丈夫",
        "なんでもない", "何でもない", "キャンセル", "ストップ", "止めて", "やめて", "切って", "バイバイ", "さようなら",
        "stop", "cancel", "nevermind", "bye", "goodbye", "thatsall", "nothing",
    )

    /** True when [text] is only an end word, give or take punctuation, spaces and a polite ending. */
    fun matches(text: String): Boolean {
        var t = text.lowercase().filter { it.isLetterOrDigit() }
        for (tail in listOf("です", "ください", "して", "ね", "よ")) {
            if (t.length > tail.length && t.endsWith(tail) && t.removeSuffix(tail) in words) { t = t.removeSuffix(tail); break }
        }
        return t in words
    }
}
