package app.halte.ui.stats

import app.halte.data.DayUsage
import app.halte.data.OpenAttempt
import app.halte.data.Outcome
import app.halte.data.formatDuration
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

// Period and aggregation maths for the stats tab. Pure Kotlin: no Android here, so it can be unit tested.
// Days are LocalDate epoch days everywhere, which keeps 23 and 25 hour days out of the sums.

enum class Span { DAY, WEEK, MONTH, YEAR }

/** A calendar day, week (from Monday), month or year. Build it with [periodOf]. */
data class Period(val span: Span, val start: LocalDate) {
    val endExclusive: LocalDate
        get() = when (span) {
            Span.DAY -> start.plusDays(1)
            Span.WEEK -> start.plusWeeks(1)
            Span.MONTH -> start.plusMonths(1)
            Span.YEAR -> start.plusYears(1)
        }
    val firstDay: Long get() = start.toEpochDay()
    val lastDay: Long get() = endExclusive.toEpochDay() - 1
    val length: Int get() = (lastDay - firstDay + 1).toInt()
    val days: LongRange get() = firstDay..lastDay

    fun previous() = periodOf(span, start.minusDays(1))
    fun next() = periodOf(span, endExclusive)
}

fun periodOf(span: Span, date: LocalDate) = Period(
    span,
    when (span) {
        Span.DAY -> date
        Span.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        Span.MONTH -> date.withDayOfMonth(1)
        Span.YEAR -> date.withDayOfYear(1)
    },
)

// Attempts

/** An attempt placed on the local calendar once, so that a year of them is not converted again for every chart. */
data class LocalAttempt(
    val day: Long,
    /** Wall-clock minute of the day, 0..1439. The hour repeated in autumn is merged with its twin. */
    val minute: Int,
    val packageName: String,
    val avoided: Boolean,
    val answer: String?,
) {
    val hour: Int get() = minute / 60
}

fun localise(attempts: List<OpenAttempt>, zone: ZoneId): List<LocalAttempt> = attempts.map {
    val at = Instant.ofEpochMilli(it.timestamp).atZone(zone)
    LocalAttempt(
        day = at.toLocalDate().toEpochDay(),
        minute = at.hour * 60 + at.minute,
        packageName = it.packageName,
        avoided = it.outcome == Outcome.ABANDONED,
        answer = it.answer?.trim()?.takeIf(String::isNotEmpty),
    )
}

fun List<LocalAttempt>.within(period: Period): List<LocalAttempt> = period.days.let { days -> filter { it.day in days } }

/** Share of openings avoided, 0..100. Null without attempts. */
fun avoidedPercent(list: List<LocalAttempt>): Int? =
    if (list.isEmpty()) null else (list.count { it.avoided } * 100.0 / list.size).roundToInt()

// Time

/** Time per day in the guarded apps. A day without any stored row is unknown, never zero. */
class UsageDays(usage: List<DayUsage>, private val guarded: Set<String>) {
    private val byDay: Map<Long, List<DayUsage>> = usage.groupBy { it.day }
    val firstDay: Long? = byDay.keys.minOrNull()

    fun guardedMs(day: Long): Long? =
        byDay[day]?.sumOf { if (it.packageName in guarded) it.ms else 0L }

    fun perApp(period: Period): Map<String, Long> {
        val totals = HashMap<String, Long>()
        period.days.forEach { day ->
            byDay[day]?.forEach { if (it.packageName in guarded) totals[it.packageName] = (totals[it.packageName] ?: 0L) + it.ms }
        }
        return totals
    }
}

/** [elapsedDays] counts the days of the period up to today included. */
data class TimeTotal(val ms: Long, val knownDays: Int, val elapsedDays: Int)

fun timeTotal(usage: UsageDays, period: Period, today: LocalDate): TimeTotal {
    val elapsed = period.firstDay..minOf(period.lastDay, today.toEpochDay())
    val known = elapsed.mapNotNull(usage::guardedMs)
    return TimeTotal(known.sum(), known.size, elapsed.count())
}

/** One bar of a chart or one cell of the calendar. [part] is the avoided share of [value], when it has one. */
data class Bar(val state: State, val value: Double = 0.0, val part: Double = 0.0, val days: Int = 1) {
    enum class State { KNOWN, MISSING, FUTURE }

    companion object {
        val Missing = Bar(State.MISSING)
        val Future = Bar(State.FUTURE)
    }
}

/** One bar per day of the period, in milliseconds. */
fun dailyTime(usage: UsageDays, period: Period, today: LocalDate): List<Bar> = period.days.map { day ->
    if (day > today.toEpochDay()) Bar.Future
    else usage.guardedMs(day)?.let { Bar(Bar.State.KNOWN, it.toDouble()) } ?: Bar.Missing
}

/** One bar per day of the period. Nothing is known before [firstAttemptDay]. */
fun dailyAttempts(list: List<LocalAttempt>, firstAttemptDay: Long?, period: Period, today: LocalDate): List<Bar> {
    val byDay = list.groupBy { it.day }
    return period.days.map { day ->
        when {
            day > today.toEpochDay() -> Bar.Future
            firstAttemptDay == null || day < firstAttemptDay -> Bar.Missing
            else -> countBar(byDay[day].orEmpty())
        }
    }
}

/** 24 bars, by local hour. */
fun hourlyAttempts(list: List<LocalAttempt>): List<Bar> {
    val byHour = list.groupBy { it.hour }
    return (0..23).map { countBar(byHour[it].orEmpty()) }
}

private fun countBar(list: List<LocalAttempt>, days: Int = 1) =
    Bar(Bar.State.KNOWN, list.size.toDouble() / days, list.count { it.avoided }.toDouble() / days, days)

/**
 * Average per known day. Today is left out because it is not over, unless it is all there is.
 * Null when no day is known.
 */
fun averageTime(usage: UsageDays, period: Period, today: LocalDate): Bar? {
    val now = today.toEpochDay()
    val known = (period.firstDay..minOf(period.lastDay, now))
        .mapNotNull { day -> usage.guardedMs(day)?.let { day to it } }
    val used = known.filter { it.first < now }.ifEmpty { known }
    return if (used.isEmpty()) null else Bar(Bar.State.KNOWN, used.sumOf { it.second }.toDouble() / used.size, days = used.size)
}

/** Same rule as [averageTime], for attempts. */
fun averageAttempts(all: List<LocalAttempt>, firstAttemptDay: Long?, period: Period, today: LocalDate): Bar? {
    val now = today.toEpochDay()
    val first = maxOf(firstAttemptDay ?: return null, period.firstDay)
    val last = minOf(period.lastDay, now)
    if (first > last) return null
    val days = if (first < now) first..minOf(last, now - 1) else now..now
    return countBar(all.filter { it.day in days }, days.count())
}

fun monthsOf(year: Period): List<Period> = (0L..11L).map { periodOf(Span.MONTH, year.start.plusMonths(it)) }

fun monthlyTime(usage: UsageDays, year: Period, today: LocalDate): List<Bar> = monthsOf(year).map {
    if (it.firstDay > today.toEpochDay()) Bar.Future else averageTime(usage, it, today) ?: Bar.Missing
}

fun monthlyAttempts(all: List<LocalAttempt>, firstAttemptDay: Long?, year: Period, today: LocalDate): List<Bar> =
    monthsOf(year).map {
        if (it.firstDay > today.toEpochDay()) Bar.Future
        else averageAttempts(all, firstAttemptDay, it, today) ?: Bar.Missing
    }

// Comparisons

/**
 * Difference in average time per day with the previous period, over finished days only. While the period is running,
 * the previous one is cut to the same number of days. Null unless both sides are known well enough: every day for
 * a day or a week (weekdays and weekends are too different to skip some), four days out of five beyond.
 */
fun timeDifference(usage: UsageDays, period: Period, today: LocalDate): Long? {
    val now = today.toEpochDay()
    val finished = (minOf(period.lastDay, now - 1) - period.firstDay + 1).toInt()
    if (finished <= 0) return null
    val previous = period.previous()
    val before = if (period.lastDay < now) previous.length else minOf(finished, previous.length)

    fun average(from: Long, days: Int): Double? {
        val known = (from until from + days).mapNotNull(usage::guardedMs)
        val needed = if (period.span == Span.DAY || period.span == Span.WEEK) days else ceil(days * 0.8).toInt()
        return if (known.size < needed) null else known.sum().toDouble() / known.size
    }
    val current = average(period.firstDay, finished) ?: return null
    return (current - (average(previous.firstDay, before) ?: return null)).toLong()
}

/** Avoided share now and before, 0..100. */
data class RateChange(val now: Int, val before: Int)

/**
 * Null unless Halte was already recording when the previous period began, with at least [MIN_FOR_RATE] attempts on
 * each side. A running period is compared with the previous one up to the same moment.
 */
fun rateChange(
    all: List<LocalAttempt>,
    firstAttemptDay: Long?,
    period: Period,
    today: LocalDate,
    minuteNow: Int,
): RateChange? {
    val previous = period.previous()
    if (firstAttemptDay == null || firstAttemptDay > previous.firstDay) return null
    val offset = today.toEpochDay() - period.firstDay
    val running = today.toEpochDay() in period.days
    val before = all.within(previous).filter {
        val day = it.day - previous.firstDay
        !running || day < offset || (day == offset && it.minute <= minuteNow)
    }
    val current = all.within(period)
    if (current.size < MIN_FOR_RATE || before.size < MIN_FOR_RATE) return null
    return RateChange(avoidedPercent(current) ?: return null, avoidedPercent(before) ?: return null)
}

const val MIN_FOR_RATE = 5

// Rankings

/** [ms] is null when the time in this app is not known for the period. */
data class AppTotal(val packageName: String, val ms: Long?, val attempts: Int, val avoided: Int)

/** [time] is null when time cannot be shown: apps are then ranked by attempts. */
fun rankApps(list: List<LocalAttempt>, time: Map<String, Long>?, guarded: Set<String>): List<AppTotal> {
    val attempts = list.groupBy { it.packageName }
    return (attempts.keys + time?.keys.orEmpty())
        .map { pkg ->
            val mine = attempts[pkg].orEmpty()
            AppTotal(
                pkg,
                if (time != null && pkg in guarded) time[pkg] ?: 0L else null,
                mine.size,
                mine.count { it.avoided },
            )
        }
        .filter { it.attempts > 0 || (it.ms ?: 0L) >= 60_000L }
        .sortedWith(compareByDescending<AppTotal> { it.ms ?: 0L }.thenByDescending { it.attempts }.thenBy { it.packageName })
}

/** Two hours starting at [startHour], possibly over midnight. */
data class RiskWindow(val startHour: Int, val count: Int, val topPackage: String, val topCount: Int)

/** Null under [MIN_FOR_RISK] attempts. A single day does not wrap: its 23 h and its 0 h are not next to each other. */
fun riskWindow(list: List<LocalAttempt>, span: Span): RiskWindow? {
    if (list.size < MIN_FOR_RISK) return null
    val perHour = IntArray(24)
    list.forEach { perHour[it.hour]++ }
    val starts = if (span == Span.DAY) 0..22 else 0..23
    val start = starts.maxByOrNull { perHour[it] + perHour[(it + 1) % 24] } ?: return null
    val inside = list.filter { it.hour == start || it.hour == (start + 1) % 24 }
    val top = inside.groupingBy { it.packageName }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .firstOrNull() ?: return null
    return RiskWindow(start, inside.size, top.key, top.value)
}

const val MIN_FOR_RISK = 10

fun topAnswers(list: List<LocalAttempt>, limit: Int = 8): List<Pair<String, Int>> =
    list.mapNotNull { it.answer }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }.take(limit)

// Scales

private val MINUTE_STEPS = listOf(5, 10, 15, 30, 60, 90, 120, 180, 240, 360)

/** Smallest round step such that [parts] steps reach [maxMs]. In milliseconds. */
fun timeStep(maxMs: Double, parts: Int): Double {
    val wanted = maxMs / 60_000 / parts
    val minutes = MINUTE_STEPS.firstOrNull { it >= wanted } ?: (ceil(wanted / 360).toInt() * 360)
    return minutes * 60_000.0
}

/** Smallest round step such that [parts] steps reach [max]. Always a whole number. */
fun countStep(max: Double, parts: Int): Double {
    val wanted = max / parts
    var unit = 1.0
    while (true) {
        for (m in listOf(1, 2, 3, 5)) if (m * unit >= wanted) return m * unit
        unit *= 10
    }
}

/** 0 for nothing, then 1 to 4. */
fun intensity(value: Double, step: Double): Int = if (value <= 0) 0 else ceil(value / step).toInt().coerceIn(1, 4)

// Words

fun plural(n: Int, one: String, many: String) = "$n ${if (n > 1) many else one}"

fun capital(text: String) = text.replaceFirstChar { it.titlecase(Locale.FRENCH) }

fun monthName(date: LocalDate): String = date.month.getDisplayName(TextStyle.FULL, Locale.FRENCH)

private fun dayNumber(date: LocalDate) = if (date.dayOfMonth == 1) "1er" else "${date.dayOfMonth}"

/** "mardi 13 mai", with the year when it is not this one. */
fun dayName(date: LocalDate, today: LocalDate): String =
    "${date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.FRENCH)} ${dayNumber(date)} ${monthName(date)}" +
        if (date.year != today.year) " ${date.year}" else ""

fun periodTitle(period: Period, today: LocalDate): String {
    val now = today.toEpochDay()
    val a = period.start
    return when (period.span) {
        Span.DAY -> when (now - period.firstDay) {
            0L -> "Aujourd'hui"
            1L -> "Hier"
            else -> capital(dayName(a, today))
        }
        Span.WEEK -> {
            val b = a.plusDays(6)
            when {
                now in period.days -> "Cette semaine"
                now in period.next().days -> "Semaine dernière"
                else -> {
                    val from = when {
                        a.year != b.year -> "${dayNumber(a)} ${monthName(a)} ${a.year}"
                        a.month != b.month -> "${dayNumber(a)} ${monthName(a)}"
                        else -> dayNumber(a)
                    }
                    val year = if (a.year != b.year || b.year != today.year) " ${b.year}" else ""
                    "$from au ${dayNumber(b)} ${monthName(b)}$year"
                }
            }
        }
        Span.MONTH -> capital("${monthName(a)} ${a.year}")
        Span.YEAR -> "${a.year}"
    }
}

fun hourText(hour: Int): String = if (hour % 24 == 0) "minuit" else "${hour % 24} h"

fun windowText(startHour: Int, hours: Int): String = "Entre ${hourText(startHour)} et ${hourText(startHour + hours)}"

private fun previousName(span: Span, running: Boolean): String = when (span) {
    Span.DAY -> "la veille"
    Span.WEEK -> if (running) "la semaine dernière" else "la semaine d'avant"
    Span.MONTH -> if (running) "le mois dernier" else "le mois d'avant"
    Span.YEAR -> if (running) "l'année dernière" else "l'année d'avant"
}

/** One sentence against the previous period, or null when there is nothing honest to compare with. */
fun timeSentence(usage: UsageDays, period: Period, today: LocalDate): String? {
    val running = today.toEpochDay() in period.days
    if (running && period.span == Span.DAY) {
        // Only whole days are stored, so a day in progress cannot be compared: give the reference instead.
        return usage.guardedMs(period.firstDay - 1)?.let { "Hier, sur toute la journée : ${formatDuration(it)}." }
    }
    val diff = timeDifference(usage, period, today) ?: return null
    val perDay = if (period.span == Span.DAY) "" else " par jour"
    val amount = when {
        abs(diff) < 60_000 -> "autant de temps$perDay que"
        diff < 0 -> "${formatDuration(-diff)} de moins$perDay que"
        else -> "${formatDuration(diff)} de plus$perDay que"
    }
    val sentence = "$amount ${previousName(period.span, running)}"
    return if (running) "Sans compter aujourd'hui, $sentence au même stade." else "${capital(sentence)}."
}

fun rateSentence(change: RateChange, period: Period, today: LocalDate): String {
    val running = today.toEpochDay() in period.days
    val than = if (running && period.span == Span.DAY) "qu'hier" else "que ${previousName(period.span, running)}"
    val stage = when {
        !running -> ""
        period.span == Span.DAY -> " à la même heure"
        else -> " au même stade"
    }
    return when {
        change.now == change.before -> "Tu renonces aussi souvent $than$stage."
        change.now > change.before -> "Tu renonces plus souvent $than$stage : ${change.now} % contre ${change.before} %."
        else -> "Tu renonces moins souvent $than$stage : ${change.now} % contre ${change.before} %."
    }
}

/** "3", or "2,4" when it is not a whole number. */
fun formatCount(value: Double): String {
    val tenths = (value * 10).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10},${tenths % 10}"
}
