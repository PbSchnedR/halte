package app.halte.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.halte.data.AppRule
import app.halte.data.Challenge
import app.halte.data.HalteDatabase
import app.halte.data.Idea
import app.halte.data.Protection
import app.halte.data.Setting
import app.halte.data.SettingKey
import app.halte.data.UsageTime
import app.halte.data.isEasier
import app.halte.data.startOfNextDay
import app.halte.data.setGoal
import app.halte.data.startOfDayMillis
import app.halte.data.syncHistory
import app.halte.setup.SetupChecks
import app.halte.setup.blocking
import app.halte.shortcuts.Shortcuts
import app.halte.shorts.ShortVideos
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { HalteTheme { HalteApp() } }
    }
}

private const val HOME = "home"
private const val APPS = "apps"
private const val STATS = "stats"
private const val PICKER = "picker"
private const val SETUP = "setup"
private const val IDEAS = "ideas"
private const val GOAL = "goal"
private const val GUARDS = "guards"
private const val INSTEAD = "instead"
private const val JOURNAL = "journal"
private const val CONFIG = "config:"

/** A little over a year, so the yearly stats can be compared with the month before. */
private const val HISTORY_DAYS = 400L

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    TODAY(HOME, "Accueil", Icons.Rounded.WbSunny),
    GUARDED(APPS, "Apps", Icons.Rounded.GridView),
    FIGURES(STATS, "Stats", Icons.Rounded.BarChart),
}

@Composable
private fun HalteApp() {
    val context = LocalContext.current
    val dao = remember { HalteDatabase.get(context).dao() }
    val scope = rememberCoroutineScope()

    // Re-run on every return to the app: the user just came back from a system settings page, or it is another day.
    var checks by remember { mutableStateOf(SetupChecks.run(context)) }
    var usageOn by remember { mutableStateOf(UsageTime.hasAccess(context)) }
    var resumes by remember { mutableIntStateOf(0) }
    var day by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        checks = SetupChecks.run(context)
        usageOn = UsageTime.hasAccess(context)
        day = LocalDate.now()
        resumes++
        scope.launch { dao.endPauses(System.currentTimeMillis()) }
    }

    val rules by remember { dao.observeRules() }.collectAsStateWithLifecycle(emptyList())
    val attempts by remember(day) { dao.observeAttemptsSince(startOfDayMillis(HISTORY_DAYS)) }
        .collectAsStateWithLifecycle(emptyList())
    val usage by remember(day) { dao.observeDayUsage(day.toEpochDay() - HISTORY_DAYS) }
        .collectAsStateWithLifecycle(emptyList())
    val results by remember { dao.observeDayResults() }.collectAsStateWithLifecycle(emptyList())
    val goal by remember { dao.observeSetting(SettingKey.DAILY_GOAL) }.collectAsStateWithLifecycle(null)
    val settings by remember { dao.observeSettings() }.collectAsStateWithLifecycle(emptyList())
    val readScreen = settings.firstOrNull { it.key == SettingKey.READ_SCREEN }?.value
    val protection = remember(settings) { Protection.of(settings) }
    val ideas by remember { dao.observeIdeas() }.collectAsStateWithLifecycle(emptyList())
    val journal by remember { dao.observeGratitudes() }.collectAsStateWithLifecycle(emptyList())
    val apps by produceState<List<InstalledApp>?>(null) {
        value = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
    }

    var usageToday by remember { mutableStateOf(emptyMap<String, Long>()) }
    LaunchedEffect(resumes, usageOn) {
        if (!usageOn) return@LaunchedEffect
        usageToday = withContext(Dispatchers.IO) { UsageTime.foreground(context, startOfDayMillis()) }
        syncHistory(context)
    }

    val goalMinutes = goal?.toIntOrNull() ?: 0
    val guarded = remember(rules) { rules.map { it.packageName }.toSet() }
    val today = remember(attempts, day) { startOfDayMillis().let { start -> attempts.filter { it.timestamp >= start } } }

    // Onboarding: on a fresh launch with something required missing, start on the checklist.
    var route by rememberSaveable { mutableStateOf(if (checks.blocking.isNotEmpty()) SETUP else HOME) }
    // Where a full-screen page goes back to.
    var tab by rememberSaveable { mutableStateOf(HOME) }
    val back = { route = tab }

    // Anything that makes a rule easier goes through a wait first, see EasierScreen.
    var easier by remember { mutableStateOf<Easier?>(null) }
    fun save(rule: AppRule) = scope.launch { dao.upsertRule(rule) }
    fun put(key: String, value: String) = scope.launch { dao.putSetting(Setting(key, value)) }
    fun pause(rule: AppRule, label: String, then: () -> Unit = {}) {
        val until = { at: Long -> easier = null; save(rule.copy(enabled = false, pausedUntil = at)); then() }
        easier = Easier(
            "Mettre $label en pause",
            listOf(
                EasierChoice("Pendant 1 heure") { until(System.currentTimeMillis() + 3_600_000) },
                EasierChoice("Jusqu'à demain") { until(startOfNextDay()) },
                EasierChoice("Jusqu'à ce que je la réactive") { until(0) },
            ),
        )
    }

    // Right after an update or a restart of the phone, Android needs a moment to start the service again.
    // Without looking twice, Halte would tell the user to fix something that is fixing itself.
    var sentToSetup by rememberSaveable { mutableStateOf(route == SETUP) }
    LaunchedEffect(resumes) {
        repeat(10) {
            if (checks.blocking.isEmpty()) return@repeat
            delay(1_000)
            checks = SetupChecks.run(context)
            if (checks.blocking.isEmpty() && sentToSetup && route == SETUP) route = HOME
        }
        sentToSetup = false
    }
    BackHandler(enabled = route != HOME) { if (route == tab) { tab = HOME; route = HOME } else back() }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(Halte.palette.page)) {
        Box(Modifier.weight(1f)) {
            AnimatedContent(
                targetState = route,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                label = "route",
            ) { r ->
                when {
                    r == HOME -> HomeScreen(
                        apps = apps.orEmpty(),
                        rules = rules,
                        today = today,
                        usageToday = usageToday,
                        usageOn = usageOn,
                        goalMinutes = goalMinutes,
                        results = results,
                        checks = checks,
                        onSetup = { route = SETUP },
                        onGoal = { route = GOAL },
                        onApps = { tab = APPS; route = APPS },
                        onAdd = { route = PICKER },
                        onEdit = { route = CONFIG + it },
                    )
                    r == APPS -> AppsScreen(
                        apps = apps.orEmpty(),
                        rules = rules,
                        today = today,
                        usageToday = usageToday,
                        usageOn = usageOn,
                        ideas = ideas,
                        onAdd = { route = PICKER },
                        onEdit = { route = CONFIG + it },
                        onToggle = { rule, on ->
                            if (on) save(rule.copy(enabled = true, pausedUntil = 0))
                            else pause(rule, appLabel(context, rule.packageName))
                        },
                        onIdeas = { route = IDEAS },
                        guards = guardsLine(protection, System.currentTimeMillis()),
                        onGuards = { route = GUARDS },
                    )
                    r == STATS -> StatsScreen(
                        apps = apps.orEmpty(),
                        attempts = attempts,
                        usage = usage,
                        usageOn = usageOn,
                        goalMinutes = goalMinutes,
                        guarded = guarded,
                        journal = journal,
                        gratitudeOn = rules.any { Challenge.GRATITUDE in it.challengeList },
                        onJournal = { route = JOURNAL },
                        onEnableUsage = {
                            context.startActivity(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                        onEdit = { route = CONFIG + it },
                    )
                    r == JOURNAL -> JournalScreen(
                        entries = journal,
                        onRemove = { scope.launch { dao.deleteGratitude(it) } },
                        onBack = back,
                    )
                    r == GOAL -> GoalScreen(
                        goalMinutes = goalMinutes,
                        usedTodayMs = rules.filter { it.enabled }.sumOf { usageToday[it.packageName] ?: 0L },
                        averageMs = remember(usage, guarded, day) {
                            val now = day.toEpochDay()
                            usage.filter { it.day in now - 7 until now }.groupBy { it.day }.values
                                .map { rows -> rows.filter { it.packageName in guarded }.sumOf { it.ms } }
                                .takeIf { it.isNotEmpty() }?.average()?.toLong()
                        },
                        usageOn = usageOn,
                        results = results,
                        onSave = { minutes -> scope.launch { setGoal(dao, minutes) }; back() },
                        onSetup = { route = SETUP },
                        onBack = back,
                    )
                    r == SETUP -> SetupScreen(checks = checks, onBack = back, onRefresh = { checks = SetupChecks.run(context) })
                    r == IDEAS -> IdeasScreen(
                        ideas = ideas,
                        onAdd = { scope.launch { dao.insertIdea(Idea(text = it)) } },
                        onRemove = { scope.launch { dao.deleteIdea(it) } },
                        onBack = back,
                        instead = protection.insteadApps.mapNotNull { pkg -> apps?.firstOrNull { it.packageName == pkg } },
                        onPickApp = { route = INSTEAD },
                        onRemoveApp = { put(SettingKey.INSTEAD_APPS, (protection.insteadApps - it).joinToString(";")) },
                    )
                    r == INSTEAD -> PickerScreen(
                        apps = apps,
                        guarded = guarded + protection.insteadApps,
                        onPick = {
                            // Those that were uninstalled since make room.
                            val kept = protection.insteadApps.filter { pkg -> apps.orEmpty().any { a -> a.packageName == pkg } }
                            put(SettingKey.INSTEAD_APPS, (kept + it).take(MAX_INSTEAD).joinToString(";"))
                            route = IDEAS
                        },
                        onBack = { route = IDEAS },
                        title = "Ouvrir à la place",
                        allTaken = "Aucune autre app à proposer.",
                        example = "Livres, musique, podcasts…",
                    )
                    r == GUARDS -> GuardsScreen(
                        protection = protection,
                        onFocus = { put(SettingKey.FOCUS_UNTIL, "${System.currentTimeMillis() + it * 60_000L}") },
                        onStopFocus = {
                            easier = Easier("Arrêter la session focus", listOf(EasierChoice("Arrêter maintenant") {
                                easier = null
                                put(SettingKey.FOCUS_UNTIL, "0")
                            }))
                        },
                        onRest = { rest ->
                            val old = protection.rest
                            val store = { easier = null; put(SettingKey.REST_HOURS, rest?.store().orEmpty()); Unit }
                            if (old == null || rest?.covers(old) == true) store()
                            else easier = Easier("Réduire les heures de repos", listOf(EasierChoice("Réduire quand même", store)))
                        },
                        onStrict = { put(SettingKey.STRICT_UNTIL, "${System.currentTimeMillis() + it * 86_400_000L}") },
                        onBack = back,
                    )
                    r == PICKER -> PickerScreen(
                        apps = apps,
                        guarded = guarded,
                        onPick = { route = CONFIG + it },
                        onBack = back,
                    )
                    r.startsWith(CONFIG) -> {
                        val pkg = r.removePrefix(CONFIG)
                        val app = apps?.firstOrNull { it.packageName == pkg }
                        val label = app?.label ?: appLabel(context, pkg)
                        val existing = rules.firstOrNull { it.packageName == pkg }
                        ConfigScreen(
                            label = label,
                            icon = app?.icon ?: loadIcon(context, pkg),
                            initial = existing ?: AppRule.defaultsFor(pkg, label),
                            isNew = existing == null,
                            onSave = { rule ->
                                when {
                                    existing == null || !isEasier(existing, rule) -> { save(rule); back() }
                                    !rule.enabled -> pause(rule, label, back)
                                    else -> easier = Easier("Alléger la règle de $label", listOf(
                                        EasierChoice("Alléger quand même") { easier = null; save(rule); back() }
                                    ))
                                }
                            },
                            onRemove = {
                                val remove = { easier = null; scope.launch { dao.deleteRule(pkg) }; back() }
                                // Already paused: the wait has been done, but strict mode still holds.
                                if (existing?.enabled == false && !protection.strictAt(System.currentTimeMillis())) remove()
                                else easier = Easier("Retirer $label", listOf(EasierChoice("Retirer quand même", remove)))
                            },
                            onBack = back,
                            shortsName = ShortVideos.nameFor(pkg),
                            shortcuts = remember(pkg) { Shortcuts.forApp(context, pkg) },
                            usageOn = usageOn,
                            screenReadingOn = readScreen == "1",
                            onAllowScreenReading = { scope.launch { dao.putSetting(Setting(SettingKey.READ_SCREEN, "1")) } },
                        )
                    }
                }
            }
        }
        if (Tab.entries.any { it.route == route }) TabBar(route) { tab = it; route = it }
    }
        // On top of the page, so the changes being made there are still there when the user keeps the rule.
        easier?.let { e ->
            // Keeps taps from reaching the page underneath.
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) { EasierScreen(
                e.what, e.choices,
                strictUntil = protection.strictUntil.takeIf { protection.strictAt(System.currentTimeMillis()) },
                onKeep = { easier = null },
            ) }
        }
    }
}

private class Easier(val what: String, val choices: List<EasierChoice>)

@Composable
private fun TabBar(route: String, onSelect: (String) -> Unit) {
    val p = Halte.palette
    NavigationBar(containerColor = p.card) {
        Tab.entries.forEach { t ->
            NavigationBarItem(
                selected = t.route == route,
                onClick = { onSelect(t.route) },
                icon = { Icon(t.icon, contentDescription = null) },
                label = { Text(t.label, style = Halte.type.bodySmall, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = p.onSun,
                    indicatorColor = p.sun,
                    selectedTextColor = p.ink,
                    unselectedIconColor = p.inkMuted,
                    unselectedTextColor = p.inkMuted,
                ),
            )
        }
    }
}
