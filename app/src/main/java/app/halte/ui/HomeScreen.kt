package app.halte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.halte.data.AppRule
import app.halte.data.Challenge
import app.halte.data.DayResult
import app.halte.data.OpenAttempt
import app.halte.data.Outcome
import app.halte.data.streakOf
import app.halte.setup.SetupCheck
import app.halte.setup.blocking
import app.halte.setup.needsAttention
import app.halte.data.formatMoment
import app.halte.shorts.ScreenMap
import app.halte.shorts.ShortVideos
import app.halte.ui.components.AppIcon
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.IconTile
import app.halte.ui.components.Landscape
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.theme.Halte
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private const val APPS_SHOWN = 5
private val Side = Modifier.padding(horizontal = 20.dp)

@Composable
fun HomeScreen(
    apps: List<InstalledApp>,
    rules: List<AppRule>,
    today: List<OpenAttempt>,
    usageToday: Map<String, Long>,
    usageOn: Boolean,
    goalMinutes: Int,
    results: List<DayResult>,
    checks: List<SetupCheck>,
    onSetup: () -> Unit,
    onGoal: () -> Unit,
    onApps: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
) {
    val p = Halte.palette
    val usedMs = rules.filter { it.enabled }.sumOf { usageToday[it.packageName] ?: 0L }
    val blocking = checks.blocking
    val attention = checks.needsAttention
    val third = (LocalConfiguration.current.screenHeightDp / 3).dp.coerceIn(200.dp, 320.dp)

    val list = rememberLazyListState()
    val statusBar = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    // Once the landscape scrolls, cards pass behind the clock: give it a plain background.
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 40 } }

    LazyColumn(
        Modifier.fillMaxSize().background(p.page).drawWithContent {
            drawContent()
            if (scrolled) drawRect(p.page, size = size.copy(height = statusBar.toPx()))
        },
        state = list,
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Hero(
                // A shorter landscape when something is blocking, so the warning shows without scrolling.
                sceneHeight = if (blocking.isNotEmpty()) 160.dp else third,
                usedMs = usedMs,
                goalMinutes = goalMinutes,
                usageOn = usageOn,
                hasApps = rules.isNotEmpty(),
                onSetup = onSetup,
                onGoal = onGoal,
            )
        }

        if (attention.isNotEmpty()) item {
            SetupCard(
                icon = if (blocking.isNotEmpty()) Icons.Rounded.PriorityHigh else Icons.Rounded.Tune,
                title = if (blocking.isNotEmpty()) "Halte ne peut pas se déclencher" else "${attention.size} réglage${plural(attention.size)} à vérifier",
                body = if (blocking.isNotEmpty()) {
                    "Il manque : " + blocking.joinToString(", ") { it.title.lowercase() } + ". Tant que ce n'est pas réglé, tes apps s'ouvrent sans pause."
                } else {
                    "Halte fonctionne, mais ton téléphone peut l'arrêter sans prévenir : " +
                        attention.joinToString(", ") { it.title.lowercase() } + "."
                },
                action = "Voir les réglages",
                urgent = blocking.isNotEmpty(),
                onAction = onSetup,
            )
        }

        if (goalMinutes > 0 && usageOn) item { StreakStrip(results) }

        if (rules.isNotEmpty()) item {
            Avoided(attempts = today.size, avoided = today.count { it.outcome == Outcome.ABANDONED })
        }

        item { GuardedApps(apps, rules, today, usageToday, usageOn, onApps, onAdd, onEdit) }
    }
}

/** The landscape says nothing on its own: everything is written on the solid card in front of it. */
@Composable
private fun Hero(
    sceneHeight: Dp,
    usedMs: Long,
    goalMinutes: Int,
    usageOn: Boolean,
    hasApps: Boolean,
    onSetup: () -> Unit,
    onGoal: () -> Unit,
) {
    val p = Halte.palette
    val usedMinutes = (usedMs / 60_000).toInt()
    val hasGoal = usageOn && goalMinutes > 0
    val statusBar = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxWidth()) {
        Landscape(
            used = if (hasGoal) usedMs / (goalMinutes * 60_000f) else 0f,
            modifier = Modifier.fillMaxWidth().height(sceneHeight + statusBar),
        )
        // On the left: the sun lives on the right, and its position is the point of the picture.
        CircleIconButton(
            Icons.Rounded.Tune, "Réglages du téléphone", onSetup,
            modifier = Modifier.padding(start = 20.dp, top = statusBar + 8.dp),
            container = p.card,
        )
        HalteCard(Modifier.padding(start = 20.dp, end = 20.dp, top = statusBar + sceneHeight - 48.dp)) {
            when {
                !usageOn -> {
                    Text("Ton temps n'est pas encore mesuré", style = Halte.type.headline)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Donne à Halte l'accès aux données d'utilisation pour voir ton temps du jour et te fixer un objectif.",
                        style = Halte.type.body, color = p.inkMuted,
                    )
                    Spacer(Modifier.height(14.dp))
                    PillButton("Autoriser", onSetup, modifier = Modifier.fillMaxWidth())
                }
                goalMinutes <= 0 -> {
                    BigTime(minutesLabel(usedMinutes), "sur tes apps aujourd'hui")
                    Spacer(Modifier.height(14.dp))
                    PillButton(
                        "Choisir un objectif", onGoal,
                        // Without any app, picking one comes first.
                        kind = if (hasApps) PillKind.Primary else PillKind.Soft,
                        modifier = Modifier.fillMaxWidth(),
                        horizontalPadding = 12.dp,
                    )
                }
                else -> Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
                        val left = goalMinutes - usedMinutes
                        val progress = "${minutesLabel(usedMinutes)} sur ${minutesLabel(goalMinutes)}"
                        if (usedMs < goalMinutes * 60_000L) {
                            // In French, "1 min" and "1 h" are singular, "1 h 05" is not.
                            BigTime(minutesLabel(left), if (left == 1 || left == 60) "restante" else "restantes")
                            Spacer(Modifier.height(4.dp))
                            Text(progress, style = Halte.type.body, color = p.inkMuted)
                        } else {
                            Text("Ton temps du jour est écoulé", style = Halte.type.headline)
                            Spacer(Modifier.height(6.dp))
                            Text("$progress. Demain, le compteur repart de zéro.", style = Halte.type.body, color = p.inkMuted)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    CircleIconButton(Icons.Rounded.Edit, "Modifier l'objectif", onGoal, container = p.cardMuted)
                }
            }
        }
    }
}

@Composable
private fun BigTime(value: String, caption: String) {
    Text(value, style = Halte.type.display.copy(fontSize = 52.sp, lineHeight = 56.sp))
    Text(caption, style = Halte.type.title)
}

private enum class DayMark(val spoken: String) {
    MET("objectif tenu"), MISSED("objectif dépassé"), UNKNOWN("pas de données")
}

/** The last seven finished days. Today is still open, so it is not judged here. */
@Composable
private fun StreakStrip(results: List<DayResult>) {
    val p = Halte.palette
    val streak = remember(results) { streakOf(results) }
    val byDay = remember(results) { results.associateBy { it.day } }
    val now = LocalDate.now()
    HalteCard(Side) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.LocalFireDepartment, container = p.sun, tint = p.onSun)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(streakTitle(streak.current), style = Halte.type.title)
                Text(
                    if (streak.best == 0) "Elle démarre dès ta première journée sous l'objectif."
                    else "Meilleure série : ${streak.best} jour${plural(streak.best)}",
                    style = Halte.type.bodySmall, color = p.inkMuted,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            for (ago in 7L downTo 1L) {
                val date = now.minusDays(ago)
                val mark = when (byDay[date.toEpochDay()]?.met) {
                    true -> DayMark.MET
                    false -> DayMark.MISSED
                    null -> DayMark.UNKNOWN
                }
                val name = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.FRENCH)
                Column(
                    Modifier.weight(1f).clearAndSetSemantics { contentDescription = "$name : ${mark.spoken}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MarkShape(mark)
                    Spacer(Modifier.height(4.dp))
                    Text(name.take(1).uppercase(Locale.FRENCH), style = Halte.type.bodySmall, color = p.inkMuted)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        // Each day is already spelled out for TalkBack.
        Text(
            "Coche : tenu. Trait : dépassé. Point : pas de données.",
            style = Halte.type.bodySmall, color = p.inkMuted, modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

/** Disc with a tick, square with a dash, or a lone dot: readable without any colour. */
@Composable
private fun MarkShape(mark: DayMark) {
    val p = Halte.palette
    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        when (mark) {
            DayMark.MET -> Box(Modifier.size(32.dp).clip(CircleShape).background(p.good), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = p.onGood, modifier = Modifier.size(20.dp))
            }
            DayMark.MISSED -> Box(
                Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(p.cardMuted), contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = null, tint = p.ink, modifier = Modifier.size(18.dp))
            }
            DayMark.UNKNOWN -> Box(Modifier.size(8.dp).clip(CircleShape).background(p.outline))
        }
    }
}

@Composable
private fun Avoided(attempts: Int, avoided: Int) {
    val p = Halte.palette
    if (avoided == 0) {
        HalteCard(Side) {
            Text(
                if (attempts == 0) "Aucune tentative d'ouverture aujourd'hui"
                else "$attempts tentative${plural(attempts)} d'ouverture aujourd'hui",
                style = Halte.type.title,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Les ouvertures que tu évites s'afficheront ici.",
                style = Halte.type.bodySmall, color = p.inkMuted,
            )
        }
        return
    }
    HalteCard(Side, color = p.good) {
        Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
            Text("$avoided", style = Halte.type.display.copy(fontSize = 44.sp, lineHeight = 48.sp), color = p.onGood)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("ouverture${plural(avoided)} évitée${plural(avoided)}", style = Halte.type.title, color = p.onGood)
                Text("sur $attempts tentative${plural(attempts)} aujourd'hui", style = Halte.type.body, color = p.onGood)
            }
        }
    }
}

@Composable
private fun GuardedApps(
    apps: List<InstalledApp>,
    rules: List<AppRule>,
    today: List<OpenAttempt>,
    usageToday: Map<String, Long>,
    usageOn: Boolean,
    onApps: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
) {
    val p = Halte.palette
    val byPkg = remember(apps) { apps.associateBy { it.packageName } }
    val attempts = remember(today) { today.groupingBy { it.packageName }.eachCount() }
    HalteCard(Side) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tes apps surveillées", style = Halte.type.title, modifier = Modifier.weight(1f))
            if (rules.isNotEmpty()) CircleIconButton(Icons.Rounded.Add, "Ajouter une app", onAdd, container = p.cardMuted, size = 48.dp)
        }
        Spacer(Modifier.height(8.dp))
        if (rules.isEmpty()) {
            Text(
                "Aucune app pour l'instant. Commence par celle que tu ouvres sans y penser.",
                style = Halte.type.body, color = p.inkMuted,
            )
            Spacer(Modifier.height(14.dp))
            PillButton("Choisir une app", onAdd, icon = Icons.Rounded.Add, modifier = Modifier.fillMaxWidth(), horizontalPadding = 12.dp)
            return@HalteCard
        }
        rules.sortedWith(
            compareByDescending<AppRule> { usageToday[it.packageName] ?: 0L }
                .thenByDescending { attempts[it.packageName] ?: 0 }
                .thenBy { byPkg[it.packageName]?.label?.lowercase() ?: it.packageName }
        ).take(APPS_SHOWN).forEachIndexed { i, rule ->
            if (i > 0) HorizontalDivider(color = p.cardMuted)
            GuardedRow(
                app = byPkg[rule.packageName],
                rule = rule,
                attemptsToday = attempts[rule.packageName] ?: 0,
                usageMs = if (usageOn) usageToday[rule.packageName] ?: 0L else null,
                onClick = { onEdit(rule.packageName) },
            )
        }
        Spacer(Modifier.height(8.dp))
        PillButton("Tout voir", onApps, kind = PillKind.Soft, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SetupCard(icon: ImageVector, title: String, body: String, action: String, urgent: Boolean, onAction: () -> Unit) {
    val p = Halte.palette
    HalteCard(Side) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, container = if (urgent) p.accent else p.cardMuted, tint = if (urgent) p.onAccent else p.ink)
            Spacer(Modifier.width(12.dp))
            Text(title, style = Halte.type.title, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Text(body, style = Halte.type.bodySmall, color = p.inkMuted)
        Spacer(Modifier.height(14.dp))
        PillButton(
            action, onAction,
            kind = if (urgent) PillKind.Accent else PillKind.Soft,
            modifier = Modifier.fillMaxWidth(),
            horizontalPadding = 12.dp,
        )
    }
}

@Composable
private fun GuardedRow(app: InstalledApp?, rule: AppRule, attemptsToday: Int, usageMs: Long?, onClick: () -> Unit) {
    val p = Halte.palette
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app?.icon, size = 48.dp, disc = p.cardMuted)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(app?.label ?: rule.packageName, style = Halte.type.title)
            Spacer(Modifier.height(2.dp))
            Text(ruleSummary(rule), style = Halte.type.bodySmall, color = if (rule.enabled) p.inkMuted else p.danger)
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            if (usageMs != null) Text(minutesLabel((usageMs / 60_000).toInt()), style = Halte.type.title)
            Text("$attemptsToday tentative${plural(attemptsToday)}", style = Halte.type.bodySmall, color = p.inkMuted)
        }
    }
}

/** What happens when the app is opened, in a few words. */
fun ruleSummary(rule: AppRule): String {
    if (!rule.enabled) return if (rule.pausedUntil > 0) "En pause, reprend ${formatMoment(rule.pausedUntil)}" else "En pause"
    return buildList {
        val challenges = rule.challengeList.distinct()
        val single = challenges.singleOrNull()
        when {
            single == null -> add("${challenges.size} défis au hasard")
            single != Challenge.BREATH -> add(challengeName(single))
            // Breathing lasts as long as the timer: without one there is nothing to do.
            rule.timerSeconds > 0 -> add("${challengeName(single)} ${rule.timerSeconds} s")
        }
        if (rule.hasQuestion) add("question")
        if (rule.confirmBeforeOpen) add("confirmation")
        if (rule.askDuration) add("durée au choix")
        else if (rule.interruptMinutes > 0) add("rappel ${rule.interruptMinutes} min")
        val shorts = ShortVideos.nameFor(rule.packageName)
        if (rule.blockShorts && shorts != null) add("$shorts bloqués")
        if (rule.hideFeed && ScreenMap.canHideFeed(rule.packageName)) add("fil masqué")
        if (rule.dailyLimitMinutes > 0) add("${rule.dailyLimitMinutes} min par jour")
    }.ifEmpty { listOf("compteur seul") }.joinToString(", ")
}

private fun challengeName(challenge: Challenge) = when (challenge) {
    Challenge.BREATH -> "respiration"
    Challenge.SHAKE -> "secouer le téléphone"
    Challenge.MEMORY -> "jeu de mémoire"
    Challenge.GRATITUDE -> "gratitude"
}
