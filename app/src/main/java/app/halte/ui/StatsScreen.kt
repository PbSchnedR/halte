package app.halte.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.halte.data.OpenAttempt
import app.halte.data.Outcome
import app.halte.data.formatDuration
import app.halte.data.startOfDayMillis
import app.halte.ui.components.AppIcon
import app.halte.ui.components.Chip
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.PillButton
import app.halte.ui.theme.Halte
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** [week] covers the last 7 days, newest first. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(
    apps: List<InstalledApp>,
    week: List<OpenAttempt>,
    usageWeek: Map<String, Long>,
    usageOn: Boolean,
    onEnableUsage: () -> Unit,
    onBack: () -> Unit,
) {
    val p = Halte.palette
    val byPkg = apps.associateBy { it.packageName }
    val abandoned = week.count { it.outcome == Outcome.ABANDONED }
    val guardedPkgs = week.map { it.packageName }.toSet()
    val guardedMs = guardedPkgs.sumOf { usageWeek[it] ?: 0L }

    Column(
        Modifier.fillMaxSize().background(p.page).safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", onBack)
            Spacer(Modifier.width(14.dp))
            Text("Ta semaine", style = Halte.type.headline, color = p.ink)
        }

        // Headline number, then the two supporting ones.
        HalteCard {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$abandoned", style = Halte.type.display, color = p.ink)
                Spacer(Modifier.width(10.dp))
                Text(
                    "renoncement${if (abandoned > 1) "s" else ""}\nsur ${week.size} tentative${if (week.size > 1) "s" else ""}",
                    style = Halte.type.body,
                    color = p.inkMuted,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (week.isEmpty()) "Pas encore de données" else "${abandoned * 100 / week.size} % de renoncement")
                if (usageOn) Chip("${formatDuration(guardedMs)} dans ces apps")
            }
        }

        HalteCard {
            Text("Jour par jour", style = Halte.type.title)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Legend(p.primary, "renoncé")
                Spacer(Modifier.width(14.dp))
                Legend(p.ink.copy(alpha = 0.22f), "ouvert")
            }
            Spacer(Modifier.height(16.dp))
            WeekChart(week)
        }

        if (!usageOn) {
            HalteCard {
                Text("Temps d'écran", style = Halte.type.title)
                Text(
                    "Autorise l'accès aux données d'utilisation pour voir le temps passé dans chaque app.",
                    style = Halte.type.bodySmall,
                    color = p.inkMuted,
                )
                Spacer(Modifier.height(12.dp))
                PillButton("Autoriser", onEnableUsage, modifier = Modifier.fillMaxWidth())
            }
        }

        val perApp = week.groupBy { it.packageName }.entries.sortedByDescending { it.value.size }
        if (perApp.isNotEmpty()) {
            HalteCard {
                Text("Par app", style = Halte.type.title)
                Spacer(Modifier.height(8.dp))
                perApp.forEachIndexed { i, (pkg, list) ->
                    if (i > 0) HorizontalDivider(color = p.cardMuted)
                    val gaveUp = list.count { it.outcome == Outcome.ABANDONED }
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(byPkg[pkg]?.icon, size = 44.dp, disc = p.cardMuted)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(byPkg[pkg]?.label ?: pkg, style = Halte.type.title, maxLines = 1)
                            Text(
                                "${list.size} tentative${if (list.size > 1) "s" else ""}, ${gaveUp * 100 / list.size} % renoncé",
                                style = Halte.type.bodySmall,
                                color = p.inkMuted,
                            )
                        }
                        if (usageOn) Text(formatDuration(usageWeek[pkg] ?: 0L), style = Halte.type.label, color = p.ink)
                    }
                }
            }
        }

        val reasons = week.mapNotNull { it.answer?.trim()?.takeIf(String::isNotEmpty) }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(8)
        if (reasons.isNotEmpty()) {
            HalteCard {
                Text("Pourquoi tu y allais", style = Halte.type.title)
                Text("Tes réponses de la semaine, les plus fréquentes d'abord.", style = Halte.type.bodySmall, color = p.inkMuted)
                Spacer(Modifier.height(14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reasons.forEach { (answer, count) -> Chip("$answer   $count") }
                }
            }
        }

        if (week.isEmpty()) {
            Text(
                "Tes stats apparaîtront ici dès ta première tentative interceptée.",
                style = Halte.type.body,
                color = p.pageMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = Halte.type.bodySmall, color = Halte.palette.inkMuted)
    }
}

/** Stacked bars: renounced at the bottom (the part that matters), opened on top. */
@Composable
private fun WeekChart(week: List<OpenAttempt>) {
    val p = Halte.palette
    val days = (6 downTo 0).map { ago ->
        val from = startOfDayMillis(ago.toLong())
        val to = startOfDayMillis(ago.toLong() - 1)
        val list = week.filter { it.timestamp in from until to }
        Triple(LocalDate.now().minusDays(ago.toLong()), list.count { it.outcome == Outcome.ABANDONED }, list.size)
    }
    val max = (days.maxOf { it.third }).coerceAtLeast(1)
    val opened = p.ink.copy(alpha = 0.22f)

    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        val slot = size.width / days.size
        val barW = slot * 0.46f
        val radius = CornerRadius(barW / 2, barW / 2)
        days.forEachIndexed { i, (_, gaveUp, total) ->
            val x = i * slot + (slot - barW) / 2
            if (total == 0) {
                // Small stub so empty days still read as days.
                drawRoundRect(opened, Offset(x, size.height - barW), Size(barW, barW), radius)
                return@forEachIndexed
            }
            val totalH = size.height * total / max
            val gaveUpH = size.height * gaveUp / max
            drawRoundRect(opened, Offset(x, size.height - totalH), Size(barW, totalH), radius)
            if (gaveUp > 0) drawRoundRect(p.primary, Offset(x, size.height - gaveUpH), Size(barW, gaveUpH), radius)
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth()) {
        days.forEach { (date, _, total) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.FRENCH).take(3),
                    style = Halte.type.bodySmall,
                    color = Halte.palette.inkMuted,
                )
                Text("$total", style = Halte.type.label, color = Halte.palette.ink)
            }
        }
    }
}
