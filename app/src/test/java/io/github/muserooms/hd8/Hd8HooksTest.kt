package io.github.muserooms.hd8

import io.github.muserooms.service.DeviceProfile
import io.github.muserooms.service.MuseRoomsRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * フォーク元を取り込んだとき、このフォークの改修が消えていないことを確かめる。
 * 失敗したら hd8/upstream-sync.md の一覧を見て、呼び出しを元のファイルへ入れ直す。
 */
class Hd8HooksTest {
    /** 呼び出し側だけを見る。hd8 パッケージと DeviceProfile 自身の中の一致は数えない。 */
    private val source = File("src/main/java").walk()
        .filter { it.extension == "kt" && it.parentFile.name != "hd8" && it.name != "DeviceProfile.kt" }
        .joinToString("\n") { it.readText() }

    private fun assertHas(text: String, vararg parts: String) {
        val missing = parts.filterNot { it in text }
        assertTrue("フォークの改修が残っていません: $missing", missing.isEmpty())
    }

    @Test fun callTroubleIsWired() = assertHas(source,
        "CallTrouble.watch(callGen, events::onVoice)", "CallTrouble.finished(callGen, call)",
        "CallTrouble.failed(callGen, e)", "CallTrouble.ended(callGen, _state.value)", "CallTrouble.preview(mode)",
        "CallTroubleView.attach(rootFrame)")

    @Test fun tabletMusicIsWired() = assertHas(source,
        "tablet ?: phone", "TabletMusic.start(app)", "TabletMusic.metadata", "TabletMusic.label(it)", "TabletMusic.checkQueue(c)",
        "if (tab != null) null else sound?.streaming", "BluetoothMusic.tag(it)", "TabletMusic.refresh()",
        "MusicInCall.start(scope", "MusicInCall.follow(m",
        "TabletMusic.playAsked(c)", "MusicApp.commands(", "MusicApp.OPEN, // HD8", "MusicApp.openIfAsked(said", "MusicInCall.afterSpeech(gen)")

    @Test fun museUsageIsWired() = assertHas(source, "MuseUsage.commands(stillPaired", "MuseUsage.forget(ctx)",
        "MuseUsage.preview(mode, appContext)", "MuseUsageView.atHome(shown", "MuseUsageView.attach(rootFrame)")

    @Test fun museMessagesAreWired() = assertHas(source, "MuseMessages.startOwnChat(ctx)", "MuseMessages.update(ctx, before, now) ?:",
        "MuseMessages.notice(appContext, n) ?:", "Hd8Version.base(params.optString(\"version\")", "Hd8Version.base(params.optString(\"since\")")

    @Test fun thirtyTwoActions() {
        assertEquals(32, Hd8Limits.MAX_ACTIONS)
        assertHas(source, "existing.size >= io.github.muserooms.hd8.Hd8Limits.MAX_ACTIONS")
    }

    @Test fun deviceProfileIsUsed() = assertHas(source, "DeviceProfile.load(ctx)", "DeviceProfile.current.displayName",
        "DeviceProfile.current.modelId", "DeviceProfile.current.modelName", "DeviceProfile.current.adaptGuide(",
        "DeviceProfile.current.isEchoShow")

    @Test fun theGuideNamesThisDevice() {
        val p = DeviceProfile.of("onyx", "Fire HD 8 (10th Generation)", "Amazon", "KFONWI", "11")
        val guide = p.adaptGuide(MuseRoomsRuntime.buildDeviceDescription("test").guide!!)
        assertHas(guide, "# Fire HD 8 (10th Generation)", "on Android 11 with", "touchscreen, mic, speaker", "(aka \"Echo Show\") is your room", "the tablet's music app", "pick music by name")
    }

    @Test fun theCoverStandsInTheMiddleOfATallCard() {
        assertEquals(22, Hd8Layout.artY(22, 200, 178))
        assertEquals(72, Hd8Layout.artY(22, 300, 178))
        assertHas(source, "Hd8Layout.artY(")
    }

    @Test fun screenAndHomeSettings() {
        assertHas(File("src/main/AndroidManifest.xml").readText(), "sensorLandscape", ".ui.HomeAlias")
        assertHas(source, "HOME_ALIAS", "designH - WIDGET_FULL_TOP", "designH - WIDGET_CARD_TOP")
        assertHas(File("build.gradle.kts").readText(), "dolphag/MuseRooms-for-FireHD8", "hd8/release.txt")
        assertHas(source, "Hd8Version.parse(it)", "Hd8Version.isNewer(candidate, current)")
        assertHas(File("../.github/workflows/release.yml").readText(), "github.repository == 'muserooms/android'")
    }
}
