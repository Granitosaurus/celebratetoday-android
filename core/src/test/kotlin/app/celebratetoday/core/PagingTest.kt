package app.celebratetoday.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PagingTest {
    private val today = LocalDate.of(2026, 12, 19)

    @Test
    fun pagesFromTodayAndFromTheShownDay() {
        assertEquals(today.plusDays(1), pageTarget(null, today, 1))
        assertEquals(today.minusDays(1), pageTarget(null, today, -1))
        assertEquals(today.plusDays(2), pageTarget(today.plusDays(1), today, 1))
    }

    @Test
    fun landingOnTodayMeansNoBrowsing() {
        assertNull(pageTarget(today.plusDays(1), today, -1))
        assertNull(pageTarget(today.plusDays(5), today, 0))
        assertNull(pageTarget(null, today, 0))
    }

    @Test
    fun pagingBackPastYesterdayStaysBrowsing() {
        assertEquals(today.minusDays(2), pageTarget(today.minusDays(1), today, -1))
    }

    @Test
    fun browsingExpiresAfterAnHour() {
        val t = 1_000_000_000L
        assertFalse(browseExpired(t, t + BROWSE_TTL.toMillis()))
        assertTrue(browseExpired(t, t + BROWSE_TTL.toMillis() + 1))
        assertTrue(browseExpired(null, t))
    }
}
