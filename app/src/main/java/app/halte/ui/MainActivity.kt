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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.halte.data.AppRule
import app.halte.data.HalteDatabase
import app.halte.data.Idea
import app.halte.data.UsageTime
import app.halte.data.startOfDayMillis
import app.halte.setup.SetupChecks
import app.halte.setup.blocking
import app.halte.ui.theme.HalteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { HalteTheme { HalteApp() } }
    }
}

private const val HOME = "home"
private const val PICKER = "picker"
private const val STATS = "stats"
private const val SETUP = "setup"
private const val IDEAS = "ideas"
private const val CONFIG = "config:"

@Composable
private fun HalteApp() {
    val context = LocalContext.current
    val dao = remember { HalteDatabase.get(context).dao() }
    val scope = rememberCoroutineScope()

    val rules by remember { dao.observeRules() }.collectAsStateWithLifecycle(emptyList())
    val week by remember { dao.observeAttemptsSince(startOfDayMillis(daysAgo = 6)) }
        .collectAsStateWithLifecycle(emptyList())
    val ideas by remember { dao.observeIdeas() }.collectAsStateWithLifecycle(emptyList())
    val apps by produceState<List<InstalledApp>?>(null) {
        value = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
    }

    // Re-run on every return to the app: the user just came back from a system settings page.
    var checks by remember { mutableStateOf(SetupChecks.run(context)) }
    var usageOn by remember { mutableStateOf(UsageTime.hasAccess(context)) }
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        checks = SetupChecks.run(context)
        usageOn = UsageTime.hasAccess(context)
        resumes++
    }
    var usageToday by remember { mutableStateOf(emptyMap<String, Long>()) }
    var usageWeek by remember { mutableStateOf(emptyMap<String, Long>()) }
    LaunchedEffect(resumes, usageOn) {
        if (!usageOn) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            usageToday = UsageTime.foreground(context, startOfDayMillis())
            usageWeek = UsageTime.foreground(context, startOfDayMillis(daysAgo = 6))
        }
    }

    val openSettings = { action: String ->
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // Onboarding: on a fresh launch with something required missing, start on the checklist.
    var route by rememberSaveable { mutableStateOf(if (checks.blocking.isNotEmpty()) SETUP else HOME) }
    BackHandler(enabled = route != HOME) { route = HOME }

    AnimatedContent(
        targetState = route,
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
        label = "route",
    ) { r ->
        when {
            r == HOME -> HomeScreen(
                apps = apps.orEmpty(),
                rules = rules,
                week = week,
                usageToday = usageToday,
                usageOn = usageOn,
                checks = checks,
                ideas = ideas,
                onIdeas = { route = IDEAS },
                onSetup = { route = SETUP },
                onStats = { route = STATS },
                onAdd = { route = PICKER },
                onEdit = { route = CONFIG + it },
            )
            r == SETUP -> SetupScreen(checks = checks, onBack = { route = HOME }, onRefresh = { checks = SetupChecks.run(context) })
            r == IDEAS -> IdeasScreen(
                ideas = ideas,
                onAdd = { scope.launch { dao.insertIdea(Idea(text = it)) } },
                onRemove = { scope.launch { dao.deleteIdea(it) } },
                onBack = { route = HOME },
            )
            r == PICKER -> PickerScreen(
                apps = apps,
                guarded = rules.map { it.packageName }.toSet(),
                onPick = { route = CONFIG + it },
                onBack = { route = HOME },
            )
            r == STATS -> StatsScreen(
                apps = apps.orEmpty(),
                week = week,
                usageWeek = usageWeek,
                usageOn = usageOn,
                onEnableUsage = { openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS) },
                onBack = { route = HOME },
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
                    onSave = { rule -> scope.launch { dao.upsertRule(rule) }; route = HOME },
                    onRemove = { scope.launch { dao.deleteRule(pkg) }; route = HOME },
                    onBack = { route = HOME },
                )
            }
        }
    }
}
