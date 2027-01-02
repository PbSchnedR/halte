package app.halte.data

import java.time.LocalDate
import java.time.ZoneId

fun startOfDayMillis(daysAgo: Long = 0): Long =
    LocalDate.now().minusDays(daysAgo)
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()

/** "42 min", "1 h 05", "0 min". */
fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${"%02d".format(minutes % 60)}"
}

fun ordinal(n: Int) = if (n == 1) "1re" else "${n}e"

/** "à 15 h 30", "demain à 7 h", "le 12 janvier à 9 h". */
fun formatMoment(at: Long, now: Long = System.currentTimeMillis()): String {
    val zone = ZoneId.systemDefault()
    val moment = java.time.Instant.ofEpochMilli(at).atZone(zone)
    val days = moment.toLocalDate().toEpochDay() - java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
    val hour = formatHour(moment.hour * 60 + moment.minute)
    return when (days) {
        0L -> "à $hour"
        1L -> "demain à $hour"
        else -> "le ${moment.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.FRENCH))} à $hour"
    }
}

/** Minutes of the day as "7 h" or "22 h 30". */
fun formatHour(minutes: Int): String =
    if (minutes % 60 == 0) "${minutes / 60} h" else "${minutes / 60} h ${"%02d".format(minutes % 60)}"
