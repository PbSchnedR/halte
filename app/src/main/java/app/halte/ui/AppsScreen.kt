package app.halte.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.halte.data.AppRule
import app.halte.data.Idea
import app.halte.data.OpenAttempt
import app.halte.data.Outcome
import app.halte.data.formatDuration
import app.halte.ui.components.AppIcon
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.IconTile
import app.halte.ui.components.Landscape
import app.halte.ui.components.PillButton
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteShapes

/** The "Apps" tab: every guarded app with its rule, and the way to the ideas shared by all of them. */
@Composable
fun AppsScreen(
    apps: List<InstalledApp>,
    rules: List<AppRule>,
    today: List<OpenAttempt>,
    usageToday: Map<String, Long>,
    usageOn: Boolean,
    ideas: List<Idea>,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onToggle: (AppRule, Boolean) -> Unit,
    onIdeas: () -> Unit,
    guards: String,
    onGuards: () -> Unit,
) {
    val p = Halte.palette
    val byPkg = apps.associateBy { it.packageName }
    val attemptsByPkg = today.groupBy { it.packageName }
    val sorted = rules.sortedBy { byPkg[it.packageName]?.label?.lowercase() ?: it.packageName }

    LazyColumn(
        Modifier.fillMaxSize().background(p.page).statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Tes apps", style = Halte.type.headline, color = p.ink)
                    if (rules.isNotEmpty()) {
                        Text(headerLine(rules), style = Halte.type.bodySmall, color = p.pageMuted)
                    }
                }
                if (rules.isNotEmpty()) {
                    CircleIconButton(Icons.Rounded.Add, "Ajouter une app", onAdd, container = p.primary, tint = p.onPrimary)
                }
            }
        }

        if (rules.isEmpty()) {
            item(key = "empty") { EmptyApps(onAdd) }
        } else {
            items(sorted, key = { "app:" + it.packageName }) { rule ->
                val attempts = attemptsByPkg[rule.packageName].orEmpty()
                GuardedAppCard(
                    app = byPkg[rule.packageName],
                    rule = rule,
                    attempts = attempts.size,
                    opened = attempts.count { it.outcome == Outcome.OPENED },
                    usageMs = if (usageOn) usageToday[rule.packageName] ?: 0L else null,
                    onEdit = { onEdit(rule.packageName) },
                    onToggle = { onToggle(rule, it) },
                )
            }
        }

        item(key = "guards") { GuardsBlock(guards, onGuards) }
        item(key = "ideas") { IdeasBlock(ideas, onIdeas) }
    }
}

private fun headerLine(rules: List<AppRule>): String {
    val n = rules.size
    val off = rules.count { !it.enabled }
    val total = if (n == 1) "1 app surveillée" else "$n apps surveillées"
    return if (off == 0) total else "$total, dont $off en pause"
}

@Composable
private fun GuardedAppCard(
    app: InstalledApp?,
    rule: AppRule,
    attempts: Int,
    opened: Int,
    usageMs: Long?,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val p = Halte.palette
    val label = app?.label ?: rule.packageName
    // With very large text the name needs the full width, or it would break in the middle of a word.
    val largeText = LocalDensity.current.fontScale > 1.4f

    Surface(shape = HalteShapes.card, color = p.card, contentColor = p.ink, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.clickable(onClickLabel = "Régler $label", onClick = onEdit).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app?.icon, size = 52.dp, disc = p.cardMuted)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    if (!largeText) NameAndRule(label, rule)
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.semantics { contentDescription = "Pause avant $label" },
                )
            }
            if (largeText) {
                Spacer(Modifier.height(10.dp))
                NameAndRule(label, rule)
            }
            Spacer(Modifier.height(12.dp))
            TodayLine(attempts, opened, usageMs)
        }
    }
}

@Composable
private fun NameAndRule(label: String, rule: AppRule) {
    val p = Halte.palette
    Column {
        Text(label, style = Halte.type.title, color = p.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(ruleSummary(rule), style = Halte.type.bodySmall, color = if (rule.enabled) p.inkMuted else p.danger)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayLine(attempts: Int, opened: Int, usageMs: Long?) {
    val p = Halte.palette
    FlowRow(
        Modifier.fillMaxWidth().clip(HalteShapes.tile).background(p.cardMuted).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (usageMs != null) Fact(Icons.Rounded.Schedule, "${formatDuration(usageMs)} aujourd'hui")
        val openings = when (opened) {
            0 -> "aucune ouverture"
            1 -> "1 ouverture"
            else -> "$opened ouvertures"
        }
        Fact(
            Icons.Rounded.TouchApp,
            when {
                attempts == 0 -> if (usageMs == null) "aucune tentative aujourd'hui" else "aucune tentative"
                attempts == opened -> openings
                else -> "$openings sur $attempts tentative${if (attempts > 1) "s" else ""}"
            },
        )
    }
}

@Composable
private fun Fact(icon: ImageVector, text: String) {
    val p = Halte.palette
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = p.ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = Halte.type.bodySmall, color = p.ink)
    }
}

@Composable
private fun EmptyApps(onAdd: () -> Unit) {
    val p = Halte.palette
    HalteCard {
        Landscape(used = 0f, modifier = Modifier.fillMaxWidth().height(150.dp).clip(HalteShapes.tile))
        Spacer(Modifier.height(18.dp))
        Text("Aucune app pour l'instant", style = Halte.type.title, color = p.ink)
        Spacer(Modifier.height(6.dp))
        Text(
            "Commence par celle que tu ouvres sans y penser. Halte mettra une pause devant.",
            style = Halte.type.body,
            color = p.inkMuted,
        )
        Spacer(Modifier.height(16.dp))
        PillButton("Choisir une app", onAdd, icon = Icons.Rounded.Add, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun GuardsBlock(line: String, onGuards: () -> Unit) {
    val p = Halte.palette
    Surface(
        onClick = onGuards, shape = HalteShapes.card, color = p.primary, contentColor = p.onPrimary,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Lock, container = p.onPrimary, tint = p.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Garde-fous", style = Halte.type.title, color = p.onPrimary)
                Text(line, style = Halte.type.bodySmall, color = p.onPrimary)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = p.onPrimary)
        }
    }
}

@Composable
private fun IdeasBlock(ideas: List<Idea>, onIdeas: () -> Unit) {
    val p = Halte.palette
    Surface(
        onClick = onIdeas,
        shape = HalteShapes.card,
        color = p.sun,
        contentColor = p.onSun,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Rounded.Lightbulb, container = p.onSun, tint = p.sun)
                Spacer(Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = p.onSun)
            }
            Spacer(Modifier.height(14.dp))
            Text("À faire plutôt", style = Halte.type.headline, color = p.onSun)
            Spacer(Modifier.height(4.dp))
            Text(
                when (ideas.size) {
                    0 -> "Note ce que tu aimerais faire à la place. Halte te le proposera quand il t'interrompt."
                    1 -> "1 idée pour toutes tes apps : « ${ideas.first().text} »."
                    else -> "${ideas.size} idées pour toutes tes apps, comme « ${ideas.first().text} »."
                },
                style = Halte.type.body,
                color = p.onSun,
            )
        }
    }
}
