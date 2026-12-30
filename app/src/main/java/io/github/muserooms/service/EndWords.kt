package io.github.muserooms.service

/**
 * Words that, said on their own, end the call. Goodbyes end it at any point; softer ones
 * ("never mind", "stop") only as the first thing said, where they cannot mean "stop talking".
 */
internal object EndWords {
    private val goodbyes = setOf(
        "終わり", "おわり", "終わって", "終わりで", "終わります", "終わりにして", "終了", "しゅうりょう", "終了して",
        "おしまい", "切って", "通話終了", "バイバイ", "ばいばい", "バイ", "さようなら", "さよなら", "じゃあね", "またね",
        "再见", "再見", "拜拜", "掰掰", "结束对话", "結束對話", "结束", "結束",
        "bye", "byebye", "goodbye", "endcall", "hangup", "thatsall",
    )
    private val firstOnly = setOf(
        "もういい", "大丈夫", "だいじょうぶ", "なんでもない", "何でもない", "キャンセル", "ストップ", "止めて", "やめて",
        "間違えた", "間違い", "取消", "没事", "沒事", "没事了", "沒事了", "算了", "stop", "cancel", "nevermind", "nothing",
    )
    private val tails = listOf("です", "ください", "します", "して", "ね", "よ", "な")

    /** True when [text] is only an end word; [first] when nothing else was said yet in this call. */
    fun matches(text: String, first: Boolean = true): Boolean {
        val t = unrepeat(normalise(text))
        if (t.isEmpty()) return false
        val words = if (first) goodbyes + firstOnly else goodbyes
        if (t in words) return true
        // A polite or soft ending: キャンセルです, バイバイね, 終了します.
        return tails.any { t.length > it.length && t.endsWith(it) && t.removeSuffix(it) in words }
    }

    /** The same word said twice or more (終わり終わり, バイバイバイバイ) counts as once. */
    private fun unrepeat(t: String): String {
        for (n in 1..t.length / 2) {
            if (t.length % n != 0) continue
            val unit = t.substring(0, n)
            if (unit.repeat(t.length / n) == t && unit.length >= 2) return unit
        }
        return t
    }

    /** Letters and digits only, lower case, with stretched sounds (バイバーイ, 終了ー) folded. */
    internal fun normalise(text: String): String {
        val t = text.lowercase().filter { it.isLetterOrDigit() || it == 'ー' || it == '〜' || it == '~' }
        return t.replace(Regex("[ー〜~]+"), "")
    }
}
