package io.github.muserooms.service

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset

/** What the iPhone said lately, kept for Muse to read. */
class NoticeLogTest {
    private val day = 24 * 60 * 60 * 1000L
    private fun e(at: Long, title: String, call: Boolean = false) = NoticeLog.Entry(at, call, "a.b", "App", title, "m")

    @Test fun keepsTheTimeAndAtMostTheLimit() {
        val log = NoticeLog(max = 3, keepMs = 2 * day)
        val now = 10 * day
        log.add(e(now - 3 * day, "old"), now)
        log.add(e(now - 3000, "a"), now)
        log.add(e(now - 2000, "b"), now)
        log.add(e(now - 1000, "c"), now)
        log.add(e(now, "d"), now)
        assertEquals(listOf("b", "c", "d"), log.entries.map { it.title })
        log.prune(now + 2 * day)
        assertEquals(emptyList<String>(), log.entries.map { it.title })
    }

    @Test fun listsNewestFirstWithLocalTimes() {
        val log = NoticeLog()
        val now = 1_767_000_000_000L
        log.add(e(now - 5 * 60_000L, "Alice", call = true), now)
        log.add(e(now - 60_000L, "Bob"), now)
        val json = log.listJson(10, ZoneOffset.UTC, now)
        assertEquals(2, json.getInt("count"))
        val first = json.getJSONArray("items").getJSONObject(0)
        assertEquals("Bob", first.getString("title"))
        assertEquals("a.b", first.getString("bundle_id"))
        assertEquals(1, first.getInt("minutes_ago"))
        assertEquals("notification", first.getString("kind"))
        assertEquals("call", json.getJSONArray("items").getJSONObject(1).getString("kind"))
        assertEquals(1, log.listJson(1, ZoneOffset.UTC, now).getInt("count"))
    }

    @Test fun aCallTellsItsNumberAndWhatCameOfIt() {
        val log = NoticeLog()
        val now = 1_767_000_000_000L
        log.add(e(now - 3000, "Alice", call = true).copy(number = "03-0000-0000", outcome = "answered", here = true, talkSeconds = 42), now)
        log.add(e(now - 2000, "Carol", call = true), now)  // kept by an older version
        log.add(e(now - 1000, "Bob"), now)
        val calls = log.listJson(10, ZoneOffset.UTC, now, calls = true).getJSONArray("items")
        assertEquals(2, calls.length())
        assertEquals("unknown", calls.getJSONObject(0).getString("outcome"))
        assertEquals(false, calls.getJSONObject(0).has("number") || calls.getJSONObject(0).has("talk_seconds"))
        val alice = calls.getJSONObject(1)
        assertEquals(listOf("03-0000-0000", "answered", 42, "echo_show"),
            listOf(alice.getString("number"), alice.getString("outcome"), alice.getInt("talk_seconds"), alice.getString("talked_on")))
        val rest = log.listJson(10, ZoneOffset.UTC, now, calls = false).getJSONArray("items")
        assertEquals("Bob", rest.getJSONObject(0).getString("title"))
        assertEquals(false, rest.getJSONObject(0).has("outcome"))
    }

    @Test fun keepsAWeekByDefault() {
        val log = NoticeLog()
        val now = 30 * day
        log.add(e(now - 6 * day, "six days"), now)
        log.add(e(now - 8 * day, "eight days"), now)
        assertEquals(listOf("six days"), log.entries.map { it.title })
    }

    @Test fun survivesARestart() {
        val log = NoticeLog()
        val now = 5 * day
        log.add(e(now - 1000, "Alice").copy(subtitle = "携帯", phoneTime = "20261228T081500", category = 1,
            number = "03-0000-0000", outcome = "answered", here = true, talkSeconds = 42), now)
        val again = NoticeLog()
        again.load(log.toJson(), now)
        assertEquals(log.entries, again.entries)
        again.load("not json", now)
        assertEquals(0, again.entries.size)
    }
}
