package app.celebratetoday.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleTest {
    @Test
    fun aMinutePastMidnight() {
        val now = ZonedDateTime.of(2026, 12, 18, 23, 0, 0, 0, ZoneId.of("Asia/Bangkok"))
        assertEquals(Duration.ofMinutes(61), untilNextDay(now))
    }

    @Test
    fun shortNightWhenClocksGoForward() {
        // Europe/Vilnius skips 03:00 to 04:00 on 29 March 2026, but midnight itself exists,
        // so the night before is an ordinary one.
        val now = ZonedDateTime.of(2026, 3, 28, 22, 0, 0, 0, ZoneId.of("Europe/Vilnius"))
        assertEquals(Duration.ofMinutes(121), untilNextDay(now))
    }

    @Test
    fun zoneWhereMidnightIsSkipped() {
        // Santiago springs forward at midnight: 6 Sep 2026 starts at 01:00.
        val now = ZonedDateTime.of(2026, 9, 5, 23, 30, 0, 0, ZoneId.of("America/Santiago"))
        assertEquals(Duration.ofMinutes(31), untilNextDay(now))
    }
}
