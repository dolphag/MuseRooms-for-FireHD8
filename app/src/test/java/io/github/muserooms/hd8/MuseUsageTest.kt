package io.github.muserooms.hd8

import io.github.muserooms.muse.protocol.CommandFailure
import io.github.muserooms.screen.ScreenGeometry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class MuseUsageTest {
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-30T13:00:00Z").toEpochMilli()
    private val hour = 3_600_000L

    private fun read(percent: Any?, resets: String?, every: Int? = null) = MuseUsage.read(
        JSONObject().put("used_percent", percent).put("resets_at", resets).put("every_hours", every), now, tokyo)

    @Test fun figuresAreRead() {
        val u = read(24, "2027-01-05T09:00:00+09:00")
        assertEquals(24, u.percent)
        assertEquals(Instant.parse("2027-01-05T00:00:00Z").toEpochMilli(), u.resetsAt)
        assertEquals(1, u.everyHours)
        assertEquals(u.resetsAt, read(0, "2027-01-05T00:00:00Z").resetsAt)
        assertEquals(u.resetsAt, read(100, "2027-01-05T09:00:00").resetsAt)
        // 日付だけなら、端末の時刻でその日の終わりまで。
        assertEquals(Instant.parse("2027-01-05T15:00:00Z").toEpochMilli(), read(24, "2027-01-05").resetsAt)
    }

    @Test fun wrongFiguresAreRefused() {
        for (bad in listOf<() -> Unit>({ read(-1, "2027-01-05") }, { read(101, "2027-01-05") }, { read(null, "2027-01-05") },
            { read(24, null) }, { read(24, "1月5日") }, { read(24, "2026-12-29") }, { read(24, "2027-01-05", 0) }, { read(24, "2027-01-05", 25) })) {
            assertEquals("invalid_params", assertThrows(CommandFailure::class.java) { bad() }.code)
        }
    }

    @Test fun oldFiguresAreHidden() {
        val u = read(24, "2027-01-05")
        assertTrue(u.isFresh(now))
        assertTrue(u.isFresh(now + 3 * hour))
        assertFalse(u.isFresh(now + 3 * hour + 1))
        assertTrue(u.isFresh(now - 60_000L))
        assertFalse(u.isFresh(now - hour))
        // 間隔を延ばせば、その分だけ待つ。
        assertTrue(read(24, "2027-01-05", 6).isFresh(now + 13 * hour))
        // リセットを過ぎたら、届いたばかりでも隠す。
        assertFalse(read(24, "2026-12-30T13:30:00Z").isFresh(now + hour / 2))
    }

    @Test fun theRingFitsBetweenTheMarkAndAFullWidget() {
        val mark = ScreenGeometry.ECHO_SHOW_5.mark
        assertTrue(MuseUsageView.TOP + MuseUsageView.SIZE <= ScreenGeometry.WIDGET_FULL_TOP)
        // ロゴの枠の下側は余白なので、重なりは数単位まで。
        assertTrue(mark.y + mark.h - MuseUsageView.TOP <= 4)
        assertTrue(MuseUsageView.colorOf(79) != MuseUsageView.colorOf(80) && MuseUsageView.colorOf(94) != MuseUsageView.colorOf(95))
    }
}
