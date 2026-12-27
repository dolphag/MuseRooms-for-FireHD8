package io.github.ttsuru.echomuse.service

import io.github.ttsuru.echomuse.screen.ScreenGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneSizeTest {
    private val geo = ScreenGeometry(960, 480, ScreenGeometry.ECHO_SHOW_5_DENSITY)

    @Test fun halfSizes() {
        assertEquals(720, SceneSize.even(1440, half = true))
        assertEquals(240, SceneSize.even(480, half = true))
        assertEquals(1440, SceneSize.even(1440, half = false))
        assertEquals(203, SceneSize.px(406, half = true))
    }

    @Test fun halfBriefUsesHalfNumbers() {
        val brief = RoomControls.brief(geo, half = true)
        assertTrue(brief.contains("exactly 720x240 (3:1)"))
        assertTrue(brief.contains("scales it up 2x"))
        assertTrue(brief.contains("You: centre x 360"))
        assertTrue(brief.contains("about 203 px tall"))
        assertFalse(brief.contains("1440x480 panorama"))
    }

    @Test fun briefAsksBeforeGenerating() {
        for (half in listOf(false, true)) {
            val brief = RoomControls.brief(geo, half = half)
            assertTrue(brief.contains("Something like this?"))
            assertTrue(brief.contains("Generate nothing until the owner says yes"))
            assertTrue(brief.contains("must meet all three of these, ahead of anything else"))
        }
    }

    @Test fun halfSceneStillPassesTheShapeCheck() {
        assertTrue(geo.sceneShapeOk(720, 240))
    }
}
