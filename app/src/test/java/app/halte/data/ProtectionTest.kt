package app.halte.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ProtectionTest {
    private val zone = ZoneId.of("Europe/Paris")
    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
    private val rule = AppRule("a", question = "Pourquoi ?", timerSeconds = 10)

    @Test fun restRunsOverMidnight() {
        // 2027-01-01 is a Friday.
        val rest = RestHours(22 * 60, 7 * 60, setOf(5))
        val end = LocalDateTime.of(2027, 1, 2, 7, 0)
        assertEquals(end, rest.endsAt(LocalDateTime.of(2027, 1, 1, 22, 0)))
        assertEquals(end, rest.endsAt(LocalDateTime.of(2027, 1, 2, 6, 59)))
        assertNull(rest.endsAt(end))
        assertNull(rest.endsAt(LocalDateTime.of(2027, 1, 1, 6, 0)))
        assertNull(rest.endsAt(LocalDateTime.of(2027, 1, 2, 23, 0)))
    }

    @Test fun restInTheDayAndStorage() {
        val rest = RestHours(9 * 60, 12 * 60, setOf(1, 5))
        assertEquals(LocalDateTime.of(2027, 1, 1, 12, 0), rest.endsAt(LocalDateTime.of(2027, 1, 1, 10, 0)))
        assertEquals(rest, RestHours.parse(rest.store()))
        assertNull(RestHours.parse(null))
        assertNull(RestHours.parse(""))
    }

    @Test fun shorterRestDoesNotCoverTheOldOne() {
        val rest = RestHours()
        assertTrue(rest.copy(start = 22 * 60).covers(rest))
        assertFalse(rest.copy(end = 6 * 60).covers(rest))
        assertFalse(rest.copy(days = setOf(1)).covers(rest))
    }

    @Test fun limitLocksUntilTomorrow() {
        val now = ms(LocalDateTime.of(2027, 1, 1, 15, 0))
        val limited = rule.copy(dailyLimitMinutes = 30)
        assertNull(lockOf(limited, Protection(), 29 * 60_000L, now, zone))
        assertNull(lockOf(limited, Protection(), null, now, zone))
        assertNull(lockOf(rule, Protection(), 999 * 60_000L, now, zone))
        assertEquals(
            Lock(Lock.Why.LIMIT, ms(LocalDateTime.of(2027, 1, 2, 0, 0))),
            lockOf(limited, Protection(), 30 * 60_000L, now, zone),
        )
    }

    @Test fun focusEnds() {
        assertEquals(Lock.Why.FOCUS, lockOf(rule, Protection(focusUntil = 1_001), 0, 1_000, zone)?.why)
        assertNull(lockOf(rule, Protection(focusUntil = 1_000), 0, 1_000, zone))
    }

    @Test fun easierRules() {
        listOf<(AppRule) -> AppRule>(
            { it.copy(enabled = false) },
            { it.copy(timerSeconds = 5) },
            { it.copy(askQuestion = false) },
            { it.copy(confirmBeforeOpen = false) },
            { it.copy(askDuration = false, interruptMinutes = 0) },
            { it.copy(askDuration = false, interruptMinutes = 60) },
        ).forEach { assertTrue(isEasier(rule, it(rule))) }
        val strict = rule.copy(challenges = "MEMORY", blockShorts = true, hideFeed = true, dailyLimitMinutes = 30)
        listOf<(AppRule) -> AppRule>(
            { it.copy(challenges = "BREATH", timerSeconds = 0) },
            { it.copy(blockShorts = false) },
            { it.copy(hideFeed = false) },
            { it.copy(dailyLimitMinutes = 0) },
            { it.copy(dailyLimitMinutes = 45) },
        ).forEach { assertTrue(isEasier(strict, it(strict))) }
    }

    @Test fun notEasier() {
        listOf<(AppRule) -> AppRule>(
            { it },
            { it.copy(timerSeconds = 20) },
            { it.copy(challenges = "SHAKE") },
            { it.copy(blockShorts = true, hideFeed = true, dailyLimitMinutes = 30) },
            { it.copy(question = "Autre ?") },
            { it.copy(askDuration = false, interruptMinutes = 5) },
        ).forEach { assertFalse(isEasier(rule, it(rule))) }
        assertFalse(isEasier(rule.copy(enabled = false), rule))
    }
}
