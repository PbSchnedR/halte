package app.halte.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HistoryTest {
    private fun day(day: Long, usedMin: Long, goal: Int = 60) = DayResult(day, goal, usedMin * 60_000)

    @Test fun `streak ends yesterday and keeps the best one`() {
        val results = listOf(day(1, 10), day(2, 10), day(3, 10), day(4, 90), day(8, 60), day(9, 5))
        assertEquals(Streak(current = 2, best = 3), streakOf(results, today = 10))
    }

    @Test fun `a missing or failed yesterday breaks the streak`() {
        assertEquals(0, streakOf(listOf(day(7, 1), day(8, 1)), today = 10).current)
        assertEquals(0, streakOf(listOf(day(8, 1), day(9, 61)), today = 10).current)
        assertEquals(Streak(0, 0), streakOf(emptyList(), today = 10))
    }

    @Test fun `a session across midnight is split, including on a 23 hour day`() {
        val paris = ZoneId.of("Europe/Paris")
        val date = LocalDate.of(2026, 3, 29) // clocks go forward
        val start = date.atStartOfDay(paris).toInstant().toEpochMilli()
        val next = date.plusDays(1).atStartOfDay(paris).toInstant().toEpochMilli()
        assertEquals(23 * 3_600_000L, next - start)
        val parts = splitByDay(start - 600_000, next + 300_000, paris)
        assertEquals(
            listOf(
                date.toEpochDay() - 1 to 600_000L,
                date.toEpochDay() to 23 * 3_600_000L,
                date.toEpochDay() + 1 to 300_000L,
            ),
            parts,
        )
    }

    @Test fun `a new goal does not rejudge earlier days`() {
        val first = withGoal(null, day = 5, minutes = 60)
        val second = withGoal(first, day = 9, minutes = 30)
        assertEquals(0, goalOn(second, 4))
        assertEquals(60, goalOn(second, 8))
        assertEquals(30, goalOn(second, 9))
    }
}
