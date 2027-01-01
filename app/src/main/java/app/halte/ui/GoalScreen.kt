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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.halte.data.DayResult
import app.halte.data.streakOf
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.components.Stepper
import app.halte.ui.theme.Halte
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val MIN_GOAL = 15
private const val MAX_GOAL = 360
/** Where the picker starts when there is neither a goal nor an average to start from. */
private const val FIRST_GOAL = 60
private val GOAL_PRESETS = listOf(30, 60, 90, 120)

/** "45 min", "1 h", "1 h 05". */
internal fun minutesLabel(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${"%02d".format(minutes % 60)}"
}

/** Steps of 5 up to an hour, then 15. */
private fun goalAbove(m: Int) = (if (m < 60) (m / 5 + 1) * 5 else (m / 15 + 1) * 15).coerceAtMost(MAX_GOAL)
private fun goalBelow(m: Int) = (if (m <= 60) (m - 1) / 5 * 5 else (m - 1) / 15 * 15).coerceAtLeast(MIN_GOAL)

/** About 15% under the average. Null when the average is already too low for that. */
private fun suggestedGoal(averageMs: Long?): Int? {
    if (averageMs == null) return null
    val target = (averageMs * 0.85 / 60_000).toInt()
    val rounded = if (target <= 60) target / 5 * 5 else target / 15 * 15
    return if (rounded < MIN_GOAL) null else rounded.coerceAtMost(MAX_GOAL)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalScreen(
    goalMinutes: Int,
    usedTodayMs: Long,
    averageMs: Long?,
    usageOn: Boolean,
    results: List<DayResult>,
    onSave: (Int) -> Unit,
    onSetup: () -> Unit,
    onBack: () -> Unit,
) {
    val p = Halte.palette
    val suggestion = suggestedGoal(averageMs)
    // Null until the user touches something, so that an average that loads late can still set the start value.
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    val value = picked ?: goalMinutes.takeIf { it > 0 } ?: suggestion ?: FIRST_GOAL

    Column(Modifier.fillMaxSize().background(p.page).safeDrawingPadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", onBack)
            Text("Ton objectif du jour", style = Halte.type.headline, color = p.ink)
            Text(
                "Le temps que tu veux passer, au plus, sur toutes tes apps surveillées réunies.",
                style = Halte.type.body, color = p.pageMuted,
            )

            HalteCard {
                Stepper(
                    value = minutesLabel(value),
                    onMinus = { picked = goalBelow(value) },
                    onPlus = { picked = goalAbove(value) },
                    minusIcon = Icons.Rounded.Remove,
                    plusIcon = Icons.Rounded.Add,
                )
                Spacer(Modifier.height(16.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GOAL_PRESETS.forEach { minutes ->
                        val on = minutes == value
                        PillButton(
                            minutesLabel(minutes),
                            onClick = { picked = minutes },
                            kind = if (on) PillKind.Primary else PillKind.Soft,
                            icon = if (on) Icons.Rounded.Check else null,
                            horizontalPadding = 18.dp,
                            modifier = Modifier.semantics { selected = on },
                        )
                    }
                }
            }

            if (!usageOn) {
                HalteCard {
                    Text("Il manque une autorisation", style = Halte.type.title)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Sans l'accès aux données d'utilisation, Halte ne peut pas mesurer ton temps. " +
                            "Tu peux déjà choisir un objectif, il comptera une fois l'accès donné.",
                        style = Halte.type.body, color = p.inkMuted,
                    )
                    Spacer(Modifier.height(14.dp))
                    PillButton("Autoriser", onSetup, kind = PillKind.Soft, modifier = Modifier.fillMaxWidth())
                }
            } else {
                HalteCard {
                    Text("Pour t'aider à choisir", style = Halte.type.title)
                    Spacer(Modifier.height(6.dp))
                    Text("Aujourd'hui : ${minutesLabel((usedTodayMs / 60_000).toInt())}", style = Halte.type.body)
                    Text(
                        if (averageMs != null) "En moyenne ces derniers jours : ${minutesLabel((averageMs / 60_000).toInt())} par jour"
                        else "Ta moyenne s'affichera après quelques jours.",
                        style = Halte.type.body, color = if (averageMs != null) p.ink else p.inkMuted,
                    )
                    if (suggestion != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Un peu en dessous de ta moyenne, c'est un bon début.",
                            style = Halte.type.bodySmall, color = p.inkMuted,
                        )
                        if (suggestion != value) {
                            Spacer(Modifier.height(14.dp))
                            PillButton(
                                "Essayer ${minutesLabel(suggestion)}", { picked = suggestion },
                                kind = PillKind.Soft, modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            StreakCard(results)

            if (goalMinutes > 0) {
                PillButton("Retirer l'objectif", { onSave(0) }, kind = PillKind.Ghost, modifier = Modifier.fillMaxWidth())
            }
        }
        PillButton(
            "Enregistrer", { onSave(value) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun StreakCard(results: List<DayResult>) {
    val p = Halte.palette
    val streak = remember(results) { streakOf(results) }
    HalteCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StreakBadge(streak.current)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(streakTitle(streak.current), style = Halte.type.title)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (streak.best == 0) "Elle démarre dès ta première journée sous l'objectif."
                    else "Ta meilleure série : ${streak.best} jour${plural(streak.best)}.",
                    style = Halte.type.body, color = p.inkMuted,
                )
            }
        }
    }
}

internal fun streakTitle(days: Int) = when (days) {
    0 -> "Pas de série en cours"
    1 -> "1 jour sous l'objectif"
    else -> "$days jours de suite"
}

internal fun plural(n: Int) = if (n > 1) "s" else ""

/** Scalloped like a postmark. The number is repeated in the text next to it, so it is hidden from TalkBack. */
@Composable
private fun StreakBadge(days: Int) {
    val p = Halte.palette
    val fill = if (days > 0) p.sun else p.cardMuted
    Box(Modifier.size(96.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val mid = Offset(size.width / 2, size.height / 2)
            val radius = size.minDimension / 2 / 1.07f
            val path = Path()
            val points = 240
            for (i in 0 until points) {
                val angle = 2 * PI * i / points
                val r = radius * (1 + 0.07 * cos(12 * angle))
                val x = mid.x + (r * cos(angle)).toFloat()
                val y = mid.y + (r * sin(angle)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, fill)
        }
        // Sized in dp: it has to fit the badge whatever the font size.
        val fontSize = with(LocalDensity.current) { 36.dp.toSp() }
        Text(
            "$days",
            style = Halte.type.headline.copy(fontSize = fontSize, lineHeight = fontSize),
            color = if (days > 0) p.onSun else p.ink,
            maxLines = 1,
        )
    }
}
