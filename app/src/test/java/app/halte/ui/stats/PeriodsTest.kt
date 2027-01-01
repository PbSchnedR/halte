package app.halte.ui.stats

import app.halte.data.DayUsage
import app.halte.data.OpenAttempt
import app.halte.data.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class PeriodsTest {
    private val today = LocalDate.of(2027, 1, 1) // a Friday
    private val paris = ZoneId.of("Europe/Paris")
    private fun row(date: LocalDate, pkg: String, min: Long) = DayUsage(date.toEpochDay(), pkg, min * 60_000)
    private fun attempt(at: LocalDateTime, outcome: String = Outcome.OPENED, pkg: String = "a") =
        OpenAttempt(0, pkg, at.atZone(paris).toInstant().toEpochMilli(), outcome, null, 3)

    @Test fun `a week starts on monday and can straddle two years`() {
        val week = periodOf(Span.WEEK, today)
        assertEquals(LocalDate.of(2026, 12, 28), week.start)
        assertEquals(7, week.length)
        assertEquals(LocalDate.of(2026, 12, 21), week.previous().start)
        assertEquals(week, week.previous().next())
        assertEquals(366, periodOf(Span.YEAR, LocalDate.of(2028, 5, 1)).length)
    }

    @Test fun `unknown days are missing, known days without the app are zero, later days are future`() {
        val usage = UsageDays(listOf(row(today, "a", 20), row(today.minusDays(1), "other", 50)), setOf("a"))
        val bars = dailyTime(usage, periodOf(Span.WEEK, today), today)
        assertEquals(Bar.State.MISSING, bars[0].state)
        assertEquals(Bar.State.KNOWN, bars[3].state)
        assertEquals(0.0, bars[3].value, 0.0)
        assertEquals(20 * 60_000.0, bars[4].value, 0.0)
        assertEquals(Bar.State.FUTURE, bars[5].state)
    }

    @Test fun `time is only compared when the previous period is known`() {
        val thisWeek = (0L..4L).map { row(LocalDate.of(2026, 12, 28).plusDays(it), "a", 30) }
        assertNull(timeDifference(UsageDays(thisWeek, setOf("a")), periodOf(Span.WEEK, today), today))
        val lastWeek = (0L..6L).map { row(LocalDate.of(2026, 12, 21).plusDays(it), "a", 60) }
        val difference = timeDifference(UsageDays(thisWeek + lastWeek, setOf("a")), periodOf(Span.WEEK, today), today)
        assertNotNull(difference)
        assertEquals(true, difference!! < 0)
    }

    @Test fun `attempts land on the local day and hour`() {
        val list = localise(listOf(attempt(LocalDateTime.of(2027, 1, 1, 0, 10), Outcome.ABANDONED)), paris)
        assertEquals(today.toEpochDay(), list.single().day)
        assertEquals(0, list.single().hour)
        assertEquals(100, avoidedPercent(list))
        assertNull(avoidedPercent(emptyList()))
    }

    @Test fun `risk window needs ten attempts`() {
        val nine = (0..8).map { attempt(LocalDateTime.of(2027, 1, 1, 14, it)) }
        assertNull(riskWindow(localise(nine, paris), Span.WEEK))
        val eleven = nine + attempt(LocalDateTime.of(2027, 1, 1, 15, 1), pkg = "b") + attempt(LocalDateTime.of(2027, 1, 1, 9, 0))
        val window = riskWindow(localise(eleven, paris), Span.WEEK)!!
        assertEquals(14, window.startHour)
        assertEquals(10, window.count)
        assertEquals("a", window.topPackage)
    }
}
