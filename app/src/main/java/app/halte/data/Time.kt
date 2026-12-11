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
