package app.halte.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DurationsTest {
    private val rule = AppRule("a")

    @Test fun longStaysOnlyWhereAllowed() {
        assertEquals(15, stays(rule).last())
        assertEquals(120, stays(rule.copy(longStays = true)).last())
        assertTrue(AppRule.defaultsFor("com.google.android.youtube", "YouTube").longStays)
        assertFalse(AppRule.defaultsFor("com.instagram.android", "Instagram").longStays)
    }

    @Test fun extensionsAfterTheTimeIsUp() {
        assertEquals(listOf(5), extensions(null, 5))
        assertEquals(listOf(0), extensions(null, 0))
        assertEquals(listOf(10), extensions(10, 5))
        assertEquals(listOf(5, 15), extensions(90, 5))
    }

    @Test fun stayText() {
        assertEquals("45 min", formatStay(45))
        assertEquals("1 h", formatStay(60))
        assertEquals("1 h 30", formatStay(90))
        assertEquals("1 h 02", formatStay(62))
    }

    @Test fun allowingLongStaysIsEasier() {
        val long = rule.copy(longStays = true)
        assertTrue(isEasier(rule, long))
        assertFalse(isEasier(long, rule))
        // The switch does nothing while the duration is not asked.
        assertFalse(isEasier(rule.copy(askDuration = false), long.copy(askDuration = false)))
        assertTrue(isEasier(rule.copy(askDuration = false), long))
        assertFalse(isEasier(long, rule.copy(askDuration = false, interruptMinutes = 60)))
        assertTrue(isEasier(rule, rule.copy(askDuration = false, interruptMinutes = 20)))
    }
}
