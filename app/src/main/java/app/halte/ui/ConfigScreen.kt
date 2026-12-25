package app.halte.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import app.halte.data.AppRule
import app.halte.ui.components.AppIcon
import app.halte.ui.components.Chip
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.LabeledField
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.components.Stepper
import app.halte.ui.components.SwitchRow
import app.halte.ui.theme.Halte

private val TIMER_PRESETS = listOf(5, 10, 20, 30)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConfigScreen(
    label: String,
    icon: ImageBitmap?,
    initial: AppRule,
    isNew: Boolean,
    onSave: (AppRule) -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
) {
    val p = Halte.palette
    var enabled by rememberSaveable { mutableStateOf(initial.enabled) }
    var timer by rememberSaveable { mutableIntStateOf(initial.timerSeconds) }
    var ask by rememberSaveable { mutableStateOf(initial.askQuestion) }
    var question by rememberSaveable { mutableStateOf(initial.question) }
    var options by rememberSaveable { mutableStateOf(initial.answerOptions) }
    var confirm by rememberSaveable { mutableStateOf(initial.confirmBeforeOpen) }
    var interrupt by rememberSaveable { mutableIntStateOf(initial.interruptMinutes) }

    Box(Modifier.fillMaxSize().background(p.page).safeDrawingPadding().imePadding()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", onBack)
                Spacer(Modifier.weight(1f))
                if (!isNew) CircleIconButton(Icons.Rounded.DeleteOutline, "Retirer cette app", onRemove, tint = p.accent)
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                AppIcon(icon, size = 72.dp)
                Spacer(Modifier.padding(start = 16.dp))
                Column {
                    Text(label, style = Halte.type.headline, color = p.ink, maxLines = 2)
                    Spacer(Modifier.height(6.dp))
                    Chip(if (isNew) "Nouvelle règle" else if (enabled) "Active" else "En pause", onPage = true)
                }
            }

            HalteCard {
                Text("Pause avant d'ouvrir", style = Halte.type.title)
                Text("Le temps d'attente, avant tout le reste.", style = Halte.type.bodySmall, color = p.inkMuted)
                Spacer(Modifier.height(16.dp))
                Stepper(
                    value = if (timer == 0) "Aucune" else "$timer s",
                    onMinus = { timer = (timer - 5).coerceAtLeast(0) },
                    onPlus = { timer = (timer + 5).coerceAtMost(120) },
                    minusIcon = Icons.Rounded.Remove,
                    plusIcon = Icons.Rounded.Add,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TIMER_PRESETS.forEach { s ->
                        PillButton(
                            "$s s",
                            onClick = { timer = s },
                            kind = if (timer == s) PillKind.Primary else PillKind.Soft,
                            modifier = Modifier.weight(1f),
                            horizontalPadding = 4.dp,
                        )
                    }
                }
            }

            HalteCard {
                SwitchRow(
                    "Poser une question",
                    ask,
                    { ask = it },
                    subtitle = "Ta réponse est gardée dans tes stats.",
                )
                AnimatedVisibility(ask) {
                    Column {
                        Spacer(Modifier.height(16.dp))
                        LabeledField(
                            label = "Question",
                            value = question,
                            onValueChange = { question = it },
                            placeholder = "Pourquoi tu ouvres $label, là ?",
                            singleLine = false,
                        )
                        Spacer(Modifier.height(14.dp))
                        LabeledField(
                            label = "Réponses proposées",
                            value = options,
                            onValueChange = { options = it },
                            placeholder = "Par réflexe ; Je m'ennuie",
                            helper = "Sépare-les par un point-virgule. Laisse vide pour une réponse libre.",
                            singleLine = false,
                        )
                        val parsed = options.split(';').map { it.trim() }.filter { it.isNotEmpty() }
                        if (parsed.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                parsed.forEach { Chip(it) }
                            }
                        }
                    }
                }
            }

            HalteCard {
                SwitchRow(
                    "Demander « Es-tu sûr ? »",
                    confirm,
                    { confirm = it },
                    subtitle = "Avec le nombre de tentatives du jour et le temps déjà passé.",
                )
            }

            HalteCard {
                SwitchRow(
                    "M'interrompre en route",
                    interrupt > 0,
                    { interrupt = if (it) 5 else 0 },
                    subtitle = "Si tu restes sur $label, Halte revient avec une idée de quoi faire plutôt.",
                )
                AnimatedVisibility(interrupt > 0) {
                    Column {
                        Spacer(Modifier.height(16.dp))
                        Stepper(
                            value = if (interrupt <= 1) "chaque minute" else "toutes les $interrupt min",
                            onMinus = { interrupt = (interrupt - 1).coerceAtLeast(1) },
                            onPlus = { interrupt = (interrupt + 1).coerceAtMost(60) },
                            minusIcon = Icons.Rounded.Remove,
                            plusIcon = Icons.Rounded.Add,
                        )
                    }
                }
            }

            if (!isNew) {
                HalteCard {
                    SwitchRow(
                        "Règle active",
                        enabled,
                        { enabled = it },
                        subtitle = "Désactive-la sans perdre tes réglages.",
                    )
                }
            }
        }

        // Fade so cards scrolling under the button do not show through around it.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp)
                .background(Brush.verticalGradient(listOf(p.page.copy(alpha = 0f), p.page, p.page)))
        )
        PillButton(
            if (isNew) "Ajouter $label" else "Enregistrer",
            onClick = {
                onSave(
                    AppRule(
                        packageName = initial.packageName,
                        enabled = enabled,
                        timerSeconds = timer,
                        askQuestion = ask,
                        question = question.trim(),
                        answerOptions = options.trim(),
                        confirmBeforeOpen = confirm,
                        interruptMinutes = interrupt,
                    )
                )
            },
            enabled = !ask || question.isNotBlank(),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}

