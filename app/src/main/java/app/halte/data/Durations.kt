package app.halte.data

private val SHORT_STAYS = listOf(2, 5, 10, 15)
private val LONG_STAYS = listOf(5, 15, 30, 60, 90, 120)

/** Apps made for long videos, where a quarter of an hour cuts in the middle. Others can be allowed one by one. */
internal val LONG_VIDEO_APPS = setOf(
    "com.google.android.youtube",
    "app.revanced.android.youtube",
    "com.netflix.mediaclient",
    "com.amazon.avod.thirdpartyclient",
    "com.disney.disneyplus",
    "tv.twitch.android.app",
    "com.dailymotion.dailymotion",
    "com.canal.android.canal",
    "fr.francetv.pluzz",
    "tv.arte.plus7",
)

/** Minutes offered when opening the app. */
fun stays(rule: AppRule): List<Int> = if (rule.longStays) LONG_STAYS else SHORT_STAYS

/**
 * Minutes offered once the time is up. After a long stay, only enough to finish what is playing:
 * offering the same again would turn one film into two.
 */
fun extensions(chosen: Int?, usual: Int): List<Int> = when {
    chosen == null -> listOf(usual)
    chosen > 15 -> listOf(5, 15)
    else -> listOf(chosen)
}

/** "45 min", "1 h", "1 h 30". */
fun formatStay(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    else -> formatHour(minutes)
}
