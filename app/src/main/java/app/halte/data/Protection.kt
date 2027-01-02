package app.halte.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Hours when every guarded app stays closed. [start] and [end] are minutes of the day; [end] may be the next morning. */
data class RestHours(
    val start: Int = 22 * 60 + 30,
    val end: Int = 7 * 60,
    /** Days on which it starts, 1 = Monday. */
    val days: Set<Int> = (1..7).toSet(),
) {
    fun store() = "$start;$end;${days.sorted().joinToString(",")}"

    private val length: Int get() = ((end - start + DAY) % DAY).let { if (it == 0) DAY else it }

    /** When the current rest ends, or null outside of it. */
    fun endsAt(now: LocalDateTime): LocalDateTime? = listOf(now.toLocalDate().minusDays(1), now.toLocalDate())
        .filter { it.dayOfWeek.value in days }
        .map { it.atStartOfDay().plusMinutes(start.toLong()) }
        .filter { now >= it && now < it.plusMinutes(length.toLong()) }
        .maxOfOrNull { it.plusMinutes(length.toLong()) }

    /** Every minute of the week covered, to compare two settings. */
    private fun minutes(): Set<Int> = buildSet {
        days.forEach { day -> repeat(length) { add(((day - 1) * DAY + start + it) % (7 * DAY)) } }
    }

    fun covers(other: RestHours): Boolean = minutes().containsAll(other.minutes())

    companion object {
        private const val DAY = 24 * 60

        fun parse(text: String?): RestHours? = runCatching {
            val (start, end, days) = text!!.split(';')
            RestHours(start.toInt(), end.toInt(), days.split(',').map { it.toInt() }.toSet())
        }.getOrNull()
    }
}

/** What applies to all guarded apps at once. */
data class Protection(
    val strictUntil: Long = 0,
    val focusUntil: Long = 0,
    val rest: RestHours? = null,
    val insteadApps: List<String> = emptyList(),
) {
    fun strictAt(now: Long) = strictUntil > now

    companion object {
        fun of(settings: List<Setting>): Protection {
            val all = settings.associate { it.key to it.value }
            return Protection(
                strictUntil = all[SettingKey.STRICT_UNTIL]?.toLongOrNull() ?: 0,
                focusUntil = all[SettingKey.FOCUS_UNTIL]?.toLongOrNull() ?: 0,
                rest = RestHours.parse(all[SettingKey.REST_HOURS]),
                insteadApps = all[SettingKey.INSTEAD_APPS].orEmpty().split(';').filter { it.isNotBlank() },
            )
        }
    }
}

/** Why a guarded app cannot be opened at all right now, and until when. */
data class Lock(val why: Why, val until: Long) {
    enum class Why { FOCUS, REST, LIMIT }
}

/** [usedTodayMs] is null when it is not known: the daily limit then cannot apply. */
fun lockOf(
    rule: AppRule,
    protection: Protection,
    usedTodayMs: Long?,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): Lock? {
    val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
    val limit = rule.dailyLimitMinutes * 60_000L
    return listOfNotNull(
        Lock(Lock.Why.FOCUS, protection.focusUntil).takeIf { protection.focusUntil > now },
        protection.rest?.endsAt(local)?.let { Lock(Lock.Why.REST, it.atZone(zone).toInstant().toEpochMilli()) },
        Lock(Lock.Why.LIMIT, startOfNextDay(now, zone)).takeIf { limit > 0 && usedTodayMs != null && usedTodayMs >= limit },
    ).maxByOrNull { it.until }
}

fun startOfNextDay(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

/**
 * True when [new] makes the app easier to open than [old]: that is what the user decided against in a calm moment,
 * so it takes a wait, and is refused in strict mode. Swapping one real challenge for another is not easier.
 */
fun isEasier(old: AppRule, new: AppRule): Boolean {
    if (!old.enabled) return false
    return !new.enabled ||
        old.hasQuestion && !new.hasQuestion ||
        old.confirmBeforeOpen && !new.confirmBeforeOpen ||
        old.blockShorts && !new.blockShorts ||
        old.hideFeed && !new.hideFeed ||
        old.dailyLimitMinutes > 0 && (new.dailyLimitMinutes == 0 || new.dailyLimitMinutes > old.dailyLimitMinutes) ||
        lessBreath(old, new) ||
        lessInterrupted(old, new)
}

private fun lessBreath(old: AppRule, new: AppRule): Boolean {
    if (Challenge.BREATH !in new.challengeList) return false
    // Breathing for a moment next to harder challenges is a way around them.
    val before = if (Challenge.BREATH in old.challengeList) old.timerSeconds else 10
    return new.timerSeconds < before
}

private fun lessInterrupted(old: AppRule, new: AppRule): Boolean {
    if (new.askDuration) return new.longStays && if (old.askDuration) !old.longStays else old.interruptMinutes > 0
    if (new.interruptMinutes == 0) return old.askDuration || old.interruptMinutes > 0
    return !old.askDuration && old.interruptMinutes in 1 until new.interruptMinutes ||
        old.askDuration && new.interruptMinutes > stays(old).last()
}
