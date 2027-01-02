package app.halte.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.halte.data.Protection
import app.halte.data.RestHours
import app.halte.data.formatHour
import app.halte.data.formatMoment
import app.halte.friction.BreathArch
import app.halte.friction.Detail
import app.halte.friction.Headline
import app.halte.friction.PauseButton
import app.halte.friction.PauseColumn
import app.halte.friction.PauseFrame
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.IconTile
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.components.Stepper
import app.halte.ui.components.SwitchRow
import app.halte.ui.theme.Halte
import kotlinx.coroutines.delay

private val FOCUS_MINUTES = listOf(25, 50, 90, 120)
private val STRICT_DAYS = listOf(1, 3, 7, 14, 21)
private val DAY_NAMES = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")
private const val STEP = 30

/** What protects all guarded apps at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuardsScreen(
    protection: Protection,
    onFocus: (minutes: Int) -> Unit,
    onStopFocus: () -> Unit,
    onRest: (RestHours?) -> Unit,
    onStrict: (days: Int) -> Unit,
    onBack: () -> Unit,
) {
    val p = Halte.palette
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(5_000); now = System.currentTimeMillis() } }
    // A session started a moment ago is later than the last tick anyway.

    var strictDays by rememberSaveable { mutableIntStateOf(7) }
    var confirmStrict by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(p.page).safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", onBack)
        Text("Garde-fous", style = Halte.type.headline, color = p.ink)
        Text("Ils valent pour toutes tes apps surveillées.", style = Halte.type.body, color = p.pageMuted)

        val focusing = protection.focusUntil > now
        HalteCard(color = if (focusing) p.sun else p.card) {
            val ink = if (focusing) p.onSun else p.ink
            IconTile(
                Icons.Rounded.SelfImprovement,
                container = if (focusing) p.onSun else p.sun, tint = if (focusing) p.sun else p.onSun,
            )
            Spacer(Modifier.height(14.dp))
            Text("Session focus", style = Halte.type.title, color = ink)
            Spacer(Modifier.height(4.dp))
            Text(
                if (focusing) "Tes apps surveillées rouvrent ${formatMoment(protection.focusUntil)}."
                else "Ferme toutes tes apps surveillées, tout de suite, pour…",
                style = Halte.type.body, color = if (focusing) p.onSun else p.inkMuted,
            )
            Spacer(Modifier.height(14.dp))
            if (focusing) {
                PillButton("Arrêter avant la fin", onStopFocus, kind = PillKind.Ghost, modifier = Modifier.fillMaxWidth())
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FOCUS_MINUTES.forEach { PillButton("$it min", { onFocus(it) }, kind = PillKind.Soft, horizontalPadding = 18.dp) }
                }
            }
        }

        RestCard(protection.rest, onRest)

        val strict = protection.strictAt(now)
        HalteCard(color = if (strict) p.good else p.card) {
            val ink = if (strict) p.onGood else p.ink
            IconTile(Icons.Rounded.Lock, container = if (strict) p.onGood else p.primary, tint = if (strict) p.good else p.onPrimary)
            Spacer(Modifier.height(14.dp))
            Text("Mode strict", style = Halte.type.title, color = ink)
            Spacer(Modifier.height(4.dp))
            if (strict) {
                Text(
                    "Actif. Tu pourras alléger tes règles ${formatMoment(protection.strictUntil)}. Tu peux toujours les durcir.",
                    style = Halte.type.body, color = ink,
                )
            } else {
                Text(
                    "Impossible de mettre une app en pause, de la retirer ou d'alléger ses règles pendant :",
                    style = Halte.type.body, color = p.inkMuted,
                )
                Spacer(Modifier.height(14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    STRICT_DAYS.forEach { d ->
                        PillButton(
                            daysText(d), { strictDays = d; confirmStrict = false },
                            kind = if (d == strictDays) PillKind.Primary else PillKind.Soft, horizontalPadding = 16.dp,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                if (confirmStrict) {
                    Text(
                        "Tu ne pourras pas revenir en arrière avant ${daysText(strictDays)}. Seuls les réglages d'Android " +
                            "permettent encore d'arrêter Halte.",
                        style = Halte.type.body, color = p.danger,
                    )
                    Spacer(Modifier.height(10.dp))
                    PillButton("Oui, pour ${daysText(strictDays)}", { confirmStrict = false; onStrict(strictDays) }, Modifier.fillMaxWidth())
                } else {
                    PillButton("Activer le mode strict", { confirmStrict = true }, Modifier.fillMaxWidth(), kind = PillKind.Soft)
                }
            }
        }
    }
}

private fun daysText(days: Int) = if (days == 1) "1 jour" else "$days jours"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RestCard(stored: RestHours?, onSave: (RestHours?) -> Unit) {
    val p = Halte.palette
    // Starts again from what is stored whenever that changes.
    var on by remember(stored) { mutableStateOf(stored != null) }
    var draft by remember(stored) { mutableStateOf(stored ?: RestHours()) }
    val wanted = draft.takeIf { on }
    HalteCard {
        IconTile(Icons.Rounded.Bedtime, container = p.cardMuted, tint = p.ink)
        Spacer(Modifier.height(14.dp))
        SwitchRow("Heures de repos", on, { on = it }, subtitle = "Tes apps surveillées restent fermées pendant ces heures.")
        if (on) {
            Spacer(Modifier.height(16.dp))
            Text("De", style = Halte.type.label, color = p.ink)
            HourStepper(draft.start) { draft = draft.copy(start = it) }
            Spacer(Modifier.height(12.dp))
            Text(if (draft.end <= draft.start) "À (le lendemain)" else "À", style = Halte.type.label, color = p.ink)
            HourStepper(draft.end) { draft = draft.copy(end = it) }
            Spacer(Modifier.height(16.dp))
            Text("Les jours où ça commence", style = Halte.type.label, color = p.ink)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DAY_NAMES.forEachIndexed { i, name ->
                    val day = i + 1
                    val picked = day in draft.days
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(if (picked) p.primary else p.cardMuted)
                            .toggleable(picked, role = Role.Checkbox) { yes ->
                                val next = if (yes) draft.days + day else draft.days - day
                                if (next.isNotEmpty()) draft = draft.copy(days = next)
                            }
                            .semantics { contentDescription = name },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(name.take(1).uppercase(), style = Halte.type.label, color = if (picked) p.onPrimary else p.ink)
                    }
                }
            }
        }
        if (wanted != stored) {
            Spacer(Modifier.height(16.dp))
            PillButton("Enregistrer", { onSave(wanted) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun HourStepper(minutes: Int, onChange: (Int) -> Unit) = Stepper(
    value = formatHour(minutes),
    onMinus = { onChange((minutes - STEP + 1440) % 1440) },
    onPlus = { onChange((minutes + STEP) % 1440) },
    minusIcon = Icons.Rounded.Remove,
    plusIcon = Icons.Rounded.Add,
)

/** One way to go through with making a rule easier. */
class EasierChoice(val text: String, val run: () -> Unit)

private const val EASIER_SECONDS = 60

/**
 * Stands between the user and an easier rule: they wrote it to hold in weak moments, and this may be one.
 * Leaving the screen starts the wait again.
 */
@Composable
fun EasierScreen(what: String, choices: List<EasierChoice>, strictUntil: Long?, onKeep: () -> Unit) {
    var waited by remember { mutableStateOf(false) }
    BackHandler(onBack = onKeep)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onKeep() }

    PauseFrame(
        icon = null,
        title = what,
        subtitle = null,
        actions = {
            PauseButton("Je garde ma règle", onClick = onKeep)
            if (waited && strictUntil == null) choices.forEach {
                Spacer(Modifier.height(8.dp))
                PauseButton(it.text, onClick = it.run, kind = PillKind.Ghost)
            }
        },
    ) {
        PauseColumn {
            when {
                strictUntil != null -> {
                    Headline("Le mode strict est actif")
                    Spacer(Modifier.height(8.dp))
                    Detail("Tu pourras changer ça ${formatMoment(strictUntil)}.")
                }
                waited -> {
                    Headline("Tu en as toujours envie\u00A0?")
                    Spacer(Modifier.height(8.dp))
                    Detail("Tu avais choisi cette règle à tête reposée.")
                }
                else -> {
                    Headline("D'abord, une minute.")
                    Spacer(Modifier.height(4.dp))
                    Detail("Si tu quittes cet écran, l'attente repart de zéro.")
                    Spacer(Modifier.height(20.dp))
                    BreathArch(EASIER_SECONDS, onDone = { waited = true })
                }
            }
        }
    }
}

/** The way to [GuardsScreen] from the list of apps. */
internal fun guardsLine(protection: Protection, now: Long): String = when {
    protection.focusUntil > now -> "Session focus en cours. Tes apps rouvrent ${formatMoment(protection.focusUntil)}."
    protection.strictAt(now) -> "Mode strict actif. Il finit ${formatMoment(protection.strictUntil)}."
    protection.rest != null -> "Repos de ${formatHour(protection.rest.start)} à ${formatHour(protection.rest.end)}."
    else -> "Session focus, heures de repos et mode strict, pour toutes tes apps."
}

