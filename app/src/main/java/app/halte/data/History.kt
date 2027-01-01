package app.halte.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Streak(val current: Int, val best: Int)

/**
 * Setting holding every goal with the day it was set: "epochDay:minutes;epochDay:minutes", oldest first, 0 = removed.
 * A list rather than one day, so that a day closed late is still measured against the goal of that day.
 */
const val GOAL_HISTORY = "daily_goal_history"

/** The system rarely remembers events for longer than this. */
private const val MAX_DAYS_BACK = 9L
private const val MIN_STORED_MS = 1_000L
private const val MAX_GOAL_CHANGES = 40

// Values of UsageEvents.Event, spelled out because some constants are newer than minSdk.
private const val RESUMED = 1
private const val PAUSED = 2
private const val SCREEN_OFF = 16
private const val SHUTDOWN = 26
private const val STARTUP = 27

private val lock = Mutex()

/** Copies what the system still remembers into day_usage, and closes finished days against the goal. Cheap to repeat. */
suspend fun syncHistory(context: Context): Unit = withContext(Dispatchers.IO) {
    if (!UsageTime.hasAccess(context)) return@withContext
    lock.withLock {
        val dao = HalteDatabase.get(context).dao()
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
        // A stored day can only be later than today if the clock was moved back.
        val from = maxOf(dao.lastUsageDay() ?: 0L, today - MAX_DAYS_BACK).coerceAtMost(today)
        val seen = readDays(context, from, now, zone) ?: return@withLock

        val ignored = setOfNotNull(context.packageName, launcherPackage(context))
        val stored = dao.observeDayUsage(from).first().associate { (it.day to it.packageName) to it.ms }
        val rows = seen.usage
            .filter { (key, ms) -> key.first >= from && key.second !in ignored && ms >= MIN_STORED_MS }
            .map { (key, ms) ->
                // The system forgets: a past day must never shrink.
                val kept = if (key.first < today) maxOf(ms, stored[key] ?: 0L) else ms
                DayUsage(key.first, key.second, kept)
            }
        if (rows.isNotEmpty()) dao.upsertDayUsage(rows)

        closeDays(dao, from, today, seen, stored + rows.associate { (it.day to it.packageName) to it.ms }, zone)
    }
}

private suspend fun closeDays(
    dao: HalteDao, from: Long, today: Long, seen: SeenDays, usage: Map<Pair<Long, String>, Long>, zone: ZoneId,
) {
    val goal = dao.getSetting(SettingKey.DAILY_GOAL)?.toIntOrNull() ?: 0
    if (goal <= 0) return
    val saved = dao.getSetting(GOAL_HISTORY)
    if (saved == null) {
        // The goal was written without setGoal: it counts from today.
        dao.putSetting(Setting(GOAL_HISTORY, withGoal(null, today, goal)))
        return
    }
    val guarded = dao.observeRules().first().filter { it.enabled }.map { it.packageName }
    if (guarded.isEmpty()) return
    val closed = dao.observeDayResults().first().mapTo(HashSet()) { it.day }
    for (day in from until today) {
        val minutes = goalOn(saved, day)
        // Nothing recorded, or the system already forgot the beginning of that day: unknown, not a success.
        val known = day in seen.active && seen.firstEvent < startOf(day, zone)
        if (minutes <= 0 || day in closed || !known) continue
        dao.insertDayResult(DayResult(day, minutes, guarded.sumOf { usage[day to it] ?: 0L }))
    }
}

/** Saves the goal and the day it starts from. 0 removes it. Results already recorded are kept. */
suspend fun setGoal(dao: HalteDao, minutes: Int): Unit = withContext(Dispatchers.IO) {
    lock.withLock {
        val history = withGoal(dao.getSetting(GOAL_HISTORY), LocalDate.now().toEpochDay(), minutes)
        dao.putSetting(Setting(GOAL_HISTORY, history))
        dao.putSetting(Setting(SettingKey.DAILY_GOAL, minutes.toString()))
    }
}

private fun parseGoals(history: String?): List<Pair<Long, Int>> = history.orEmpty().split(';').mapNotNull { entry ->
    val day = entry.substringBefore(':').toLongOrNull()
    val minutes = entry.substringAfter(':', "").toIntOrNull()
    if (day == null || minutes == null) null else day to minutes
}

internal fun withGoal(history: String?, day: Long, minutes: Int): String =
    (parseGoals(history).filter { it.first < day } + (day to minutes))
        .takeLast(MAX_GOAL_CHANGES)
        .joinToString(";") { "${it.first}:${it.second}" }

/** Goal in force on [day], 0 when there was none yet. */
internal fun goalOn(history: String?, day: Long): Int =
    parseGoals(history).lastOrNull { it.first <= day }?.second ?: 0

/**
 * Consecutive days with the goal met, ending yesterday, or [today] when it already has a result.
 * A day without a result breaks the streak.
 */
fun streakOf(results: List<DayResult>, today: Long = LocalDate.now().toEpochDay()): Streak {
    val met = results.filter { it.met }.mapTo(HashSet()) { it.day }
    var day = if (results.any { it.day == today }) today else today - 1
    var current = 0
    while (day in met) { current++; day-- }

    var best = 0
    var run = 0
    var previous: Long? = null
    for (d in met.sorted()) {
        run = if (previous == d - 1) run + 1 else 1
        best = maxOf(best, run)
        previous = d
    }
    return Streak(current, best)
}

private class SeenDays(
    /** (epoch day, package) to milliseconds in the foreground. */
    val usage: Map<Pair<Long, String>, Long>,
    /** Days with at least one event, whatever the app. */
    val active: Set<Long>,
    val firstEvent: Long,
)

/** Reads one day more than asked, to know which app was already open at the first midnight. Null = nothing to read. */
private fun readDays(context: Context, fromDay: Long, now: Long, zone: ZoneId): SeenDays? {
    val events = context.getSystemService(UsageStatsManager::class.java)
        .queryEvents(startOf(fromDay - 1, zone), now) ?: return null
    val event = UsageEvents.Event()
    val openSince = HashMap<String, Long>()
    val usage = HashMap<Pair<Long, String>, Long>()
    val active = HashSet<Long>()
    var first = Long.MAX_VALUE
    var last = 0L

    fun close(pkg: String, end: Long) {
        val start = openSince.remove(pkg) ?: return
        splitByDay(start, end, zone).forEach { (day, ms) -> usage.merge(day to pkg, ms, Long::plus) }
    }

    while (events.getNextEvent(event)) {
        val at = event.timeStamp
        first = minOf(first, at)
        active += Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
        when (event.eventType) {
            RESUMED -> event.packageName?.let { openSince.putIfAbsent(it, at) }
            PAUSED -> event.packageName?.let { close(it, at) }
            // Without these, an app whose "paused" was lost would seem open for days.
            SCREEN_OFF, SHUTDOWN -> openSince.keys.toList().forEach { close(it, at) }
            // The phone died without a shutdown event: nothing is known after the last one before it.
            STARTUP -> openSince.keys.toList().forEach { close(it, last) }
        }
        last = at
    }
    if (first == Long.MAX_VALUE) return null
    openSince.keys.toList().forEach { close(it, now) }
    return SeenDays(usage, active, first)
}

/** Cuts a session at each local midnight. Goes through dates, so 23 and 25 hour days come out right. */
internal fun splitByDay(start: Long, end: Long, zone: ZoneId): List<Pair<Long, Long>> = buildList {
    var at = start
    while (at < end) {
        val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
        val stop = minOf(end, startOf(day + 1, zone))
        add(day to stop - at)
        at = stop
    }
}

private fun startOf(day: Long, zone: ZoneId): Long =
    LocalDate.ofEpochDay(day).atStartOfDay(zone).toInstant().toEpochMilli()

private fun launcherPackage(context: Context): String? = context.packageManager.resolveActivity(
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
)?.activityInfo?.packageName
