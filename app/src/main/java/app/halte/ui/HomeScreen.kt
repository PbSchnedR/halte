package app.halte.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.halte.data.AppRule
import app.halte.data.Idea
import app.halte.data.OpenAttempt
import app.halte.data.Outcome
import app.halte.data.formatDuration
import app.halte.data.startOfDayMillis
import app.halte.setup.SetupCheck
import app.halte.setup.blocking
import app.halte.setup.needsAttention
import app.halte.ui.components.AppIcon
import app.halte.ui.components.Chip
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.theme.Halte

private enum class Day { EMPTY, GOOD, MID, ROUGH }

@Composable
fun HomeScreen(
    apps: List<InstalledApp>,
    rules: List<AppRule>,
    week: List<OpenAttempt>,
    usageToday: Map<String, Long>,
    usageOn: Boolean,
    checks: List<SetupCheck>,
    ideas: List<Idea>,
    onIdeas: () -> Unit,
    onSetup: () -> Unit,
    onStats: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
) {
    val p = Halte.palette
    val todayStart = startOfDayMillis()
    val today = week.filter { it.timestamp >= todayStart }
    val abandoned = today.count { it.outcome == Outcome.ABANDONED }
    val day = when {
        today.isEmpty() -> Day.EMPTY
        abandoned * 10 >= today.size * 6 -> Day.GOOD
        abandoned * 10 >= today.size * 3 -> Day.MID
        else -> Day.ROUGH
    }
    // The whole page shifts colour with the day, like a mood ring.
    val tone by animateColorAsState(
        when (day) {
            Day.EMPTY, Day.GOOD -> p.toneGood
            Day.MID -> p.toneMid
            Day.ROUGH -> p.toneBad
        },
        tween(600),
        label = "tone",
    )
    val onTone = if (day == Day.ROUGH) p.onToneBad else p.ink
    val onToneMuted = if (day == Day.ROUGH) p.onToneBad.copy(alpha = 0.85f) else p.pageMuted
    val guardedMs = rules.sumOf { usageToday[it.packageName] ?: 0L }
    val byPkg = apps.associateBy { it.packageName }

    LazyColumn(
        Modifier.fillMaxSize().background(tone),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp,
            top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 8.dp,
            bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Halte", style = Halte.type.headline, color = onTone, modifier = Modifier.weight(1f))
                CircleIconButton(Icons.Rounded.Tune, "Réglages du téléphone", onSetup, tint = onTone, container = onTone.copy(alpha = 0.1f))
                Spacer(Modifier.width(10.dp))
                CircleIconButton(Icons.Rounded.BarChart, "Statistiques", onStats, tint = onTone, container = onTone.copy(alpha = 0.1f))
            }
        }

        item { Hero(day, today.size, abandoned, onTone, onToneMuted) }

        item {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                if (usageOn) Chip("${formatDuration(guardedMs)} sur tes apps", Icons.Rounded.Schedule, color = onTone.copy(alpha = 0.1f), contentColor = onToneMuted, onPage = true)
                Chip(
                    "${rules.size} app${if (rules.size > 1) "s" else ""} surveillée${if (rules.size > 1) "s" else ""}",
                    Icons.Rounded.Shield, color = onTone.copy(alpha = 0.1f), contentColor = onToneMuted, onPage = true,
                )
            }
        }

        // Shown above everything else: if this is not right, nothing else on the screen matters.
        val blocking = checks.blocking
        val attention = checks.needsAttention
        if (attention.isNotEmpty()) item {
            SetupCard(
                icon = if (blocking.isNotEmpty()) Icons.Rounded.PriorityHigh else Icons.Rounded.Tune,
                title = if (blocking.isNotEmpty()) "Halte ne peut pas se déclencher" else "${attention.size} réglage${if (attention.size > 1) "s" else ""} à vérifier",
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

        item {
            HalteCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tes apps", style = Halte.type.title, modifier = Modifier.weight(1f))
                    CircleIconButton(Icons.Rounded.Add, "Ajouter une app", onAdd, container = p.cardMuted, size = 44.dp)
                }
                Spacer(Modifier.height(8.dp))
                if (rules.isEmpty()) {
                    Text(
                        "Aucune app pour l'instant. Commence par celle que tu ouvres sans y penser.",
                        style = Halte.type.body,
                        color = p.inkMuted,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    PillButton("Choisir une app", onAdd, icon = Icons.Rounded.Add, modifier = Modifier.fillMaxWidth())
                } else {
                    rules.sortedBy { byPkg[it.packageName]?.label?.lowercase() ?: it.packageName }
                        .forEachIndexed { i, rule ->
                            if (i > 0) HorizontalDivider(color = p.cardMuted)
                            GuardedRow(
                                app = byPkg[rule.packageName],
                                rule = rule,
                                attemptsToday = today.count { it.packageName == rule.packageName },
                                usageMs = if (usageOn) usageToday[rule.packageName] ?: 0L else null,
                                onClick = { onEdit(rule.packageName) },
                            )
                        }
                }
            }
        }

        item {
            HalteCard {
                Text("À faire plutôt", style = Halte.type.title)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (ideas.isEmpty()) "Note ce que tu aimerais faire à la place. Halte te le proposera quand il t'interrompt."
                    else "${ideas.size} idée${if (ideas.size > 1) "s" else ""}. Halte en pioche une au hasard quand il t'interrompt.",
                    style = Halte.type.bodySmall,
                    color = p.inkMuted,
                )
                Spacer(Modifier.height(14.dp))
                PillButton("Modifier les idées", onIdeas, kind = PillKind.Soft, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Hero(day: Day, attempts: Int, abandoned: Int, onTone: Color, onToneMuted: Color) {
    val p = Halte.palette
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(212.dp).clip(CircleShape).background(p.card),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$abandoned", style = Halte.type.display, color = p.ink)
                Text(
                    if (attempts == 0) "aucune tentative" else "sur $attempts tentative${if (attempts > 1) "s" else ""}",
                    style = Halte.type.body,
                    color = p.inkMuted,
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(
            when (day) {
                Day.EMPTY -> "Rien à signaler aujourd'hui."
                Day.GOOD -> "Tu tiens bon. Continue comme ça."
                Day.MID -> "Une fois sur deux. Chaque pause compte."
                Day.ROUGH -> "Grosse journée. Laisse le timer finir."
            },
            style = Halte.type.headline,
            color = onTone,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (attempts == 0) "Le chiffre au centre, c'est le nombre de fois où tu as renoncé."
            else "Renoncements aujourd'hui, sur toutes tes apps.",
            style = Halte.type.bodySmall,
            color = onToneMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SetupCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    action: String,
    urgent: Boolean,
    onAction: () -> Unit,
) {
    val p = Halte.palette
    HalteCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (urgent) p.accent else p.cardMuted),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (urgent) p.onAccent else p.ink, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(title, style = Halte.type.title)
        }
        Spacer(Modifier.height(10.dp))
        Text(body, style = Halte.type.bodySmall, color = p.inkMuted)
        Spacer(Modifier.height(14.dp))
        PillButton(
            action,
            onAction,
            kind = if (urgent) PillKind.Accent else PillKind.Primary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun GuardedRow(app: InstalledApp?, rule: AppRule, attemptsToday: Int, usageMs: Long?, onClick: () -> Unit) {
    val p = Halte.palette
    Row(
        Modifier.fillMaxWidth().clip(RowShape).clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app?.icon, size = 48.dp, disc = p.cardMuted)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(app?.label ?: rule.packageName, style = Halte.type.title, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(ruleSummary(rule), style = Halte.type.bodySmall, color = if (rule.enabled) p.inkMuted else p.accent, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("$attemptsToday×", style = Halte.type.title)
            if (usageMs != null) Text(formatDuration(usageMs), style = Halte.type.bodySmall, color = p.inkMuted)
        }
    }
}

private val RowShape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)

fun ruleSummary(rule: AppRule): String = when {
    !rule.enabled -> "En pause"
    else -> buildList {
        if (rule.timerSeconds > 0) add("${rule.timerSeconds} s")
        if (rule.hasQuestion) add("question")
        if (rule.confirmBeforeOpen) add("confirmation")
        if (rule.interruptMinutes > 0) add("rappel ${rule.interruptMinutes} min")
    }.ifEmpty { listOf("compteur seul") }.joinToString(", ")
}
