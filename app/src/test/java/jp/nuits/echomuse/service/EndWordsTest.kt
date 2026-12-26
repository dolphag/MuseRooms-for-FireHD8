package jp.nuits.echomuse.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndWordsTest {
    @Test fun endWordsAlone() {
        for (t in listOf("終わり", "終わり。", "終了", "もういいよ", "キャンセルです", "Stop.", "never mind", "バイバイ！")) {
            assertTrue(t, EndWords.matches(t))
        }
    }

    @Test fun sentencesWithEndWordsAreNot() {
        for (t in listOf("終わりの時間を教えて", "今日の予定は？", "ストップウォッチ", "")) {
            assertFalse(t, EndWords.matches(t))
        }
    }
}
