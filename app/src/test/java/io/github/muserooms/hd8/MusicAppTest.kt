package io.github.muserooms.hd8

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicAppTest {
    @Test fun openingWordsAreRead() {
        for (said in listOf("Spotifyを開いて", "スポティファイ開いて。", "Hey Muse, Spotifyを起動して", "Spotifyのアプリを立ち上げてください",
            "Spotifyの画面を表示して", "open Spotify", "Open the Spotify app please")) assertTrue(said, MusicApp.asksToOpen(said))
    }

    @Test fun otherWordsGoToMuse() {
        for (said in listOf("Spotifyで米津玄師を再生して", "Spotifyを開いて米津玄師を再生して", "Spotifyを再生して", "Spotifyを閉じて",
            "天気を開いて", "Spotifyって何", "Spotify", "")) assertFalse(said, MusicApp.asksToOpen(said))
    }
}
