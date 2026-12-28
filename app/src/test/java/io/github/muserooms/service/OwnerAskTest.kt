package io.github.muserooms.service

import io.github.muserooms.service.OwnerAsk.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class OwnerAskTest {
    private fun answer(said: String) = OwnerAsk.voiceAnswer(said)

    @Test fun yesForThisTime() {
        for (said in listOf("許可", "いいよ", "うん、いいよ。", "はい", "どうぞ", "読んで", "OK", "Allow")) {
            assertEquals(said, Answer.ONCE, answer(said))
        }
    }

    @Test fun yesForGood() {
        for (said in listOf("今後も許可", "いつもいいよ", "これからは読んでいいよ", "Always allow")) {
            assertEquals(said, Answer.ALWAYS, answer(said))
        }
    }

    @Test fun noWinsOverYesWords() {
        for (said in listOf("拒否", "だめ", "いいえ", "ううん", "許可しない", "今後は読まないで", "やめて", "No", "Deny")) {
            assertEquals(said, Answer.DENY, answer(said))
        }
    }

    @Test fun otherTalkIsNotAnAnswer() {
        assertNull(answer("昨日の天気はどうだった？"))
        assertNull(answer("いいです"))
        assertNull(answer(""))
        assertNull(answer("Allow it now please and then tell me what came in"))
    }

    @Test fun onlyAClearYesTakesMusesCall() {
        for (yes in listOf("いいよ", "いいよ！", "うん、いいよ", "はい", "どうぞ", "大丈夫", "ヘイミューズ、いいよ", "OK", "Sure",
            "いいですよ", "うんうん", "はい、お願いします", "もちろんいいよ", "Yeah sure",
            "いいよどうした？", "いいよ、どうしたの？", "うん、なに？", "はい、何？",
            "良いよ、どう？", "良いよどうした？", "イイヨ", "オッケー", "ええよ", "了解", "よろしくお願いします")) {
            assertTrue(yes, OwnerAsk.clearYes(yes))
        }
        for (no in listOf("だめ", "今はだめ", "あとで", "いいよ、でもあとで", "大丈夫じゃない", "見ない", "いや",
            "音量下げて", "今日の天気は", "", "うーん",
            "うん、ちょっと待って", "はい、今忙しい", "大丈夫、今忙しい", "いいよって言いたいけど", "無理")) {
            assertFalse(no, OwnerAsk.clearYes(no))
        }
    }
}
