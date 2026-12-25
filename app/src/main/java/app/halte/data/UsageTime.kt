package app.halte.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/**
 * Time in the foreground per app, read from the system's usage events (needs "Usage access").
 * Events are used rather than the daily aggregates, because aggregates are bucketed by the system
 * and can spill over from the previous day.
 */
object UsageTime {

    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Milliseconds in the foreground per package between [from] and [to]. Empty without access. */
    fun foreground(context: Context, from: Long, to: Long = System.currentTimeMillis()): Map<String, Long> {
        if (!hasAccess(context)) return emptyMap()
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val events = usm.queryEvents(from, to)
        val event = UsageEvents.Event()
        val openSince = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName
            when (event.eventType) {
                // ACTIVITY_RESUMED / ACTIVITY_PAUSED share these values (1 and 2) on every API level.
                RESUMED -> openSince.putIfAbsent(pkg, event.timeStamp)
                PAUSED -> openSince.remove(pkg)?.let { start ->
                    total[pkg] = (total[pkg] ?: 0L) + (event.timeStamp - start)
                }
            }
        }
        // Still in the foreground right now.
        openSince.forEach { (pkg, start) -> total[pkg] = (total[pkg] ?: 0L) + (to - start) }
        return total
    }

    /** App whose screen came up last, or null when unknown (no access, or no app switch in the last [withinMs]). */
    fun topPackage(context: Context, withinMs: Long): String? {
        if (!hasAccess(context)) return null
        val now = System.currentTimeMillis()
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(now - withinMs, now)
            ?: return null
        val event = UsageEvents.Event()
        var top: String? = null
        while (events.getNextEvent(event)) if (event.eventType == RESUMED) top = event.packageName
        return top
    }

    private const val RESUMED = 1
    private const val PAUSED = 2
}
