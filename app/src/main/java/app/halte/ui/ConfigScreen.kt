package app.halte.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.halte.data.AppRule
import app.halte.data.Challenge
import app.halte.data.formatDuration
import app.halte.shortcuts.Shortcut
import app.halte.shorts.ScreenMap
import app.halte.ui.components.AppIcon
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.IconTile
import app.halte.ui.components.LabeledField
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.components.Stepper
import app.halte.ui.components.SwitchRow
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteShapes

private val TIMER_PRESETS = listOf(5, 10, 20, 30)
private const val DEFAULT_INTERRUPT = 5

private enum class ConfigDialog { NONE, CONSENT, CONSENT_FEED, REMOVE, LEAVE }

/**
 * The rule of one app. Nothing is stored until the user saves, except the consent to screen reading,
 * which is app-wide and goes through [onAllowScreenReading].
 */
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
    /** What the app calls its short videos, or null when Halte cannot spot them there. */
    shortsName: String?,
    shortcuts: List<Shortcut>,
    screenReadingOn: Boolean,
    onAllowScreenReading: () -> Unit,
    /** Without it the time spent is unknown, and a daily limit cannot work. */
    usageOn: Boolean,
) {
    val p = Halte.palette
    var enabled by rememberSaveable { mutableStateOf(initial.enabled) }
    var challenges by rememberSaveable { mutableStateOf(initial.challenges) }
    var timer by rememberSaveable { mutableIntStateOf(initial.timerSeconds) }
    var ask by rememberSaveable { mutableStateOf(initial.askQuestion) }
    var question by rememberSaveable { mutableStateOf(initial.question) }
    var options by rememberSaveable { mutableStateOf(initial.answerOptions) }
    var confirm by rememberSaveable { mutableStateOf(initial.confirmBeforeOpen) }
    var askDuration by rememberSaveable { mutableStateOf(initial.askDuration) }
    var longStays by rememberSaveable { mutableStateOf(initial.longStays) }
    var interrupt by rememberSaveable { mutableIntStateOf(initial.interruptMinutes) }
    /** Comes back when the switch is turned off then on again. */
    var lastInterrupt by rememberSaveable {
        mutableIntStateOf(if (initial.interruptMinutes > 0) initial.interruptMinutes else DEFAULT_INTERRUPT)
    }
    var blockShorts by rememberSaveable { mutableStateOf(initial.blockShorts) }
    var hideFeed by rememberSaveable { mutableStateOf(initial.hideFeed) }
    var limit by rememberSaveable { mutableIntStateOf(initial.dailyLimitMinutes) }
    var showShortcuts by rememberSaveable { mutableStateOf(initial.showShortcuts) }

    /** The caller stores the consent in the background: do not wait for it to come back. */
    var justAllowed by rememberSaveable { mutableStateOf(false) }
    val canReadScreen = screenReadingOn || justAllowed
    var dialog by rememberSaveable { mutableStateOf(ConfigDialog.NONE) }
    var refusedLast by rememberSaveable { mutableStateOf(false) }

    val edited = initial.copy(
        enabled = enabled,
        pausedUntil = if (enabled) 0 else initial.pausedUntil,
        hideFeed = hideFeed,
        dailyLimitMinutes = limit,
        challenges = challenges,
        timerSeconds = timer,
        askQuestion = ask,
        question = question.trim(),
        answerOptions = options.trim(),
        confirmBeforeOpen = confirm,
        askDuration = askDuration,
        longStays = longStays,
        interruptMinutes = interrupt,
        blockShorts = blockShorts,
        showShortcuts = showShortcuts,
    )
    val canHideFeed = ScreenMap.canHideFeed(initial.packageName)
    val selected = edited.challengeList.distinct()
    val dirty = edited != initial
    val valid = !ask || question.isNotBlank()
    val leave: () -> Unit = {
        if (dirty) { dialog = ConfigDialog.LEAVE } else { onBack() }
    }

    BackHandler(enabled = dirty) { dialog = ConfigDialog.LEAVE }

    Column(Modifier.fillMaxSize().background(p.page).safeDrawingPadding().imePadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", leave)
            ConfigHeader(label, icon, isNew, enabled) { enabled = it }

            // The one thing to look at: the whole rule in one sentence, rewritten at every change.
            HalteCard(color = if (enabled) p.sun else p.cardMuted) {
                Text(
                    ruleSentence(label, edited, shortsName.takeIf { canReadScreen }),
                    style = Halte.type.title,
                    color = if (enabled) p.onSun else p.ink,
                )
            }

            GroupTitle("Avant d'ouvrir")

            HalteCard {
                Text("Ton défi pendant la pause", style = Halte.type.title)
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        refusedLast && selected.size == 1 -> "Il en faut au moins un. Choisis-en un autre avant d'enlever celui-ci."
                        selected.size == 1 -> "Tu peux en choisir plusieurs."
                        else -> "Halte en choisit un au hasard à chaque fois."
                    },
                    style = Halte.type.bodySmall,
                    color = p.inkMuted,
                )
                Spacer(Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Challenge.entries.forEach { challenge ->
                        ChallengeTile(challenge, checked = challenge in selected) { on ->
                            val next = if (on) selected + challenge else selected - challenge
                            refusedLast = next.isEmpty()
                            if (next.isNotEmpty()) {
                                challenges = Challenge.entries.filter { it in next }.joinToString(";") { it.name }
                            }
                        }
                    }
                }
                AnimatedVisibility(Challenge.BREATH in selected) {
                    Column {
                        Spacer(Modifier.height(18.dp))
                        Text("Temps pour respirer", style = Halte.type.label, color = p.ink)
                        Spacer(Modifier.height(10.dp))
                        Stepper(
                            value = if (timer == 0) "Aucun" else "$timer s",
                            onMinus = { timer = (timer - 5).coerceAtLeast(0) },
                            onPlus = { timer = (timer + 5).coerceAtMost(120) },
                            minusIcon = Icons.Rounded.Remove,
                            plusIcon = Icons.Rounded.Add,
                        )
                        Spacer(Modifier.height(12.dp))
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TIMER_PRESETS.forEach { s ->
                                PillButton(
                                    "$s s",
                                    onClick = { timer = s },
                                    kind = if (timer == s) PillKind.Primary else PillKind.Soft,
                                    horizontalPadding = 16.dp,
                                )
                            }
                        }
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
                        if (edited.options.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                edited.options.forEach { AnswerPreview(it) }
                            }
                        }
                    }
                }
                CardDivider()
                SwitchRow(
                    "Demander « Es-tu sûr ? »",
                    confirm,
                    { confirm = it },
                    subtitle = "Avec le nombre de tentatives du jour et le temps déjà passé.",
                )
            }

            GroupTitle("Pendant")

            HalteCard {
                SwitchRow(
                    "Choisir ma durée à chaque fois",
                    askDuration,
                    { askDuration = it },
                    subtitle = if (askDuration) "Tu dis combien de temps tu veux en ouvrant $label. Halte revient quand c'est fini."
                    else "Halte ne te demande pas combien de temps tu veux.",
                )
                AnimatedVisibility(askDuration) {
                    Column {
                        CardDivider()
                        SwitchRow(
                            "Longues durées",
                            longStays,
                            { longStays = it },
                            subtitle = if (longStays) "Jusqu'à 2 h, pour regarder une vidéo longue sans être coupé."
                            else "15 min au plus. Active-les pour les vidéos longues.",
                        )
                    }
                }
                AnimatedVisibility(!askDuration) {
                    Column {
                        CardDivider()
                        SwitchRow(
                            "M'interrompre en route",
                            interrupt > 0,
                            { on ->
                                if (on) {
                                    interrupt = lastInterrupt
                                } else {
                                    lastInterrupt = interrupt
                                    interrupt = 0
                                }
                            },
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
                }
            }

            HalteCard {
                SwitchRow(
                    "Limite par jour",
                    limit > 0,
                    { limit = if (it) initial.dailyLimitMinutes.takeIf { m -> m > 0 } ?: 30 else 0 },
                    subtitle = "Ensuite, $label reste fermée jusqu'au lendemain.",
                )
                AnimatedVisibility(limit > 0) {
                    Column(Modifier.padding(top = 16.dp)) {
                        Stepper(
                            value = formatDuration(limit * 60_000L),
                            onMinus = { limit = (limit - 5).coerceAtLeast(5) },
                            onPlus = { limit = (limit + 5).coerceAtMost(240) },
                            minusIcon = Icons.Rounded.Remove,
                            plusIcon = Icons.Rounded.Add,
                        )
                    }
                }
                if (limit > 0 && !usageOn) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Halte ne connaît pas ton temps d'écran : autorise l'accès aux données d'utilisation dans l'onglet Stats.",
                        style = Halte.type.bodySmall,
                        color = p.danger,
                    )
                }
            }

            if (shortsName != null) {
                HalteCard {
                    SwitchRow(
                        "Bloquer les $shortsName",
                        blockShorts,
                        { on ->
                            if (on && !canReadScreen) { dialog = ConfigDialog.CONSENT } else { blockShorts = on }
                        },
                        subtitle = "Leur icône est cachée aussi. Le reste de $label marche comme d'habitude.",
                    )
                    if (canHideFeed) {
                        CardDivider()
                        SwitchRow(
                            "Seulement mes abonnements",
                            hideFeed,
                            { on ->
                                if (on && !canReadScreen) { dialog = ConfigDialog.CONSENT_FEED } else { hideFeed = on }
                            },
                            subtitle = "Cache le fil suggéré et Explorer. Un bouton ouvre le fil des comptes que tu suis.",
                        )
                    }
                    // The rule asks for it, but the consent is missing: say so instead of pretending.
                    if ((blockShorts || hideFeed) && !canReadScreen) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Rien n'est bloqué pour l'instant : tu n'as pas autorisé Halte à regarder l'écran.",
                            style = Halte.type.bodySmall,
                            color = p.danger,
                        )
                        Spacer(Modifier.height(10.dp))
                        PillButton(
                            "Autoriser",
                            { dialog = if (blockShorts) ConfigDialog.CONSENT else ConfigDialog.CONSENT_FEED },
                            kind = PillKind.Soft,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (shortcuts.isNotEmpty()) {
                GroupTitle("Raccourcis")
                HalteCard {
                    SwitchRow(
                        "Proposer des raccourcis",
                        showShortcuts,
                        { showShortcuts = it },
                        subtitle = "Pendant la pause, pour aller droit à ce que tu viens faire.",
                    )
                    AnimatedVisibility(showShortcuts) {
                        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            shortcuts.forEach { shortcut ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconTile(shortcut.icon, container = p.good, tint = p.onGood)
                                    Spacer(Modifier.width(12.dp))
                                    Text(shortcut.label, style = Halte.type.label, color = p.ink, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            if (!isNew) {
                OutlinedButton(
                    onClick = { dialog = ConfigDialog.REMOVE },
                    shape = HalteShapes.pill,
                    border = BorderStroke(1.dp, p.danger),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = p.danger),
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 56.dp),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Retirer cette app", style = Halte.type.label, textAlign = TextAlign.Center)
                }
            }
        }

        // Only there when there is something to save, so its arrival is the reminder.
        AnimatedVisibility(isNew || dirty) {
            SaveBar(
                text = if (isNew) "Ajouter cette app" else "Enregistrer",
                message = when {
                    !valid -> "Écris ta question, ou désactive-la."
                    !isNew -> "Tes changements ne sont pas encore enregistrés."
                    else -> null
                },
                enabled = valid,
                onSave = { onSave(edited) },
            )
        }
    }

    when (dialog) {
        ConfigDialog.NONE -> Unit
        ConfigDialog.CONSENT, ConfigDialog.CONSENT_FEED -> HalteDialog(
            title = "Halte doit regarder l'écran",
            paragraphs = listOf(
                (if (dialog == ConfigDialog.CONSENT) "Pour repérer les ${shortsName.orEmpty()}" else "Pour cacher le fil suggéré") + ", Halte doit regarder ce qui est affiché dans $label.",
                "Rien n'est enregistré et rien ne quitte ton téléphone : Halte n'a pas accès à Internet.",
                "Si $label change après une mise à jour, le blocage peut ne plus marcher.",
            ),
            confirm = "Autoriser",
            onConfirm = {
                onAllowScreenReading()
                justAllowed = true
                if (dialog == ConfigDialog.CONSENT) blockShorts = true else hideFeed = true
                dialog = ConfigDialog.NONE
            },
            dismiss = "Non merci",
            onDismiss = {
                // Also turns it off when the rule asked for it without the consent.
                if (dialog == ConfigDialog.CONSENT) blockShorts = false else hideFeed = false
                dialog = ConfigDialog.NONE
            },
            onClose = { dialog = ConfigDialog.NONE },
        )
        ConfigDialog.REMOVE -> HalteDialog(
            title = "Retirer $label ?",
            paragraphs = listOf(
                "L'app s'ouvrira sans pause et ses réglages seront effacés. Tes stats restent.",
                "Pour arrêter un moment seulement, mets-la plutôt en pause en haut de cette page.",
            ),
            confirm = "Retirer",
            confirmColor = p.danger,
            onConfirm = { dialog = ConfigDialog.NONE; onRemove() },
            dismiss = "Annuler",
            onDismiss = { dialog = ConfigDialog.NONE },
        )
        ConfigDialog.LEAVE -> HalteDialog(
            title = if (isNew) "Partir sans ajouter $label ?" else "Partir sans enregistrer ?",
            paragraphs = listOf(
                if (isNew) "$label n'est pas encore surveillée. Si tu pars, tes réglages seront perdus."
                else "Tes changements sur $label seront perdus.",
            ),
            confirm = if (!valid) "Rester" else if (isNew) "Ajouter" else "Enregistrer",
            onConfirm = { dialog = ConfigDialog.NONE; if (valid) onSave(edited) },
            dismiss = "Partir",
            onDismiss = { dialog = ConfigDialog.NONE; onBack() },
            onClose = { dialog = ConfigDialog.NONE },
        )
    }
}

@Composable
private fun ConfigHeader(label: String, icon: ImageBitmap?, isNew: Boolean, enabled: Boolean, onEnabled: (Boolean) -> Unit) {
    val p = Halte.palette
    // With very large text the name needs the full width, or it would break in the middle of a word.
    val largeText = LocalDensity.current.fontScale > 1.4f
    val name = @Composable {
        Text(
            label, style = Halte.type.headline, color = p.ink, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
    }
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(icon, size = 72.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                if (!largeText) name()
                if (isNew) {
                    Text("Nouvelle règle", style = Halte.type.label, color = p.pageMuted)
                } else {
                    Row(
                        Modifier.clip(HalteShapes.pill)
                            .toggleable(value = enabled, role = Role.Switch, onValueChange = onEnabled)
                            .heightIn(min = 48.dp).padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Switch(checked = enabled, onCheckedChange = null)
                        Spacer(Modifier.width(10.dp))
                        Text(if (enabled) "Active" else "En pause", style = Halte.type.label, color = p.ink)
                    }
                }
            }
        }
        if (largeText) {
            Spacer(Modifier.height(10.dp))
            name()
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = Halte.type.headline,
        color = Halte.palette.ink,
        modifier = Modifier.padding(top = 16.dp).semantics { heading() },
    )
}

@Composable
private fun CardDivider() {
    HorizontalDivider(Modifier.padding(vertical = 18.dp), color = Halte.palette.cardMuted)
}

@Composable
private fun ChallengeTile(challenge: Challenge, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = Halte.palette
    Row(
        Modifier.fillMaxWidth().clip(HalteShapes.tile)
            .background(if (checked) p.cardMuted else Color.Transparent)
            .border(if (checked) 2.dp else 1.dp, if (checked) p.primary else p.outline, HalteShapes.tile)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (challenge) {
            Challenge.BREATH -> IconTile(Icons.Rounded.Air, container = p.good, tint = p.onGood)
            Challenge.SHAKE -> IconTile(Icons.Rounded.Vibration, container = p.sun, tint = p.onSun)
            Challenge.MEMORY -> IconTile(Icons.Rounded.Psychology, container = p.primary, tint = p.onPrimary)
            Challenge.GRATITUDE -> IconTile(Icons.Rounded.Favorite, container = p.accent, tint = p.onAccent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when (challenge) {
                    Challenge.BREATH -> "Respirer"
                    Challenge.SHAKE -> "Secouer le téléphone"
                    Challenge.MEMORY -> "Mémoire"
                    Challenge.GRATITUDE -> "Gratitude"
                },
                style = Halte.type.label,
                color = p.ink,
            )
            Text(
                when (challenge) {
                    Challenge.BREATH -> "Attendre en suivant ton souffle."
                    Challenge.SHAKE -> "Bouger un peu avant d'entrer."
                    Challenge.MEMORY -> "Un petit jeu de mémoire."
                    Challenge.GRATITUDE -> "Écrire une chose qui t'a fait du bien. À relire dans Stats."
                },
                style = Halte.type.bodySmall,
                color = p.inkMuted,
            )
        }
        Spacer(Modifier.width(8.dp))
        val box: ImageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank
        Icon(box, contentDescription = null, tint = if (checked) p.primary else p.outline)
    }
}

/** Like a Chip, but a long answer wraps instead of being cut. */
@Composable
private fun AnswerPreview(text: String) {
    val p = Halte.palette
    Text(
        text,
        style = Halte.type.bodySmall,
        color = p.ink,
        modifier = Modifier.clip(HalteShapes.tile).background(p.cardMuted).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun SaveBar(text: String, message: String?, enabled: Boolean, onSave: () -> Unit) {
    val p = Halte.palette
    Column(Modifier.fillMaxWidth().background(p.page)) {
        HorizontalDivider(color = p.cardMuted)
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (message != null) {
                Text(
                    message,
                    style = Halte.type.bodySmall,
                    color = if (enabled) p.pageMuted else p.danger,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            PillButton(text, onSave, enabled = enabled, horizontalPadding = 12.dp, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** [onClose] = tapped outside or back, when that means something else than [onDismiss]. */
@Composable
private fun HalteDialog(
    title: String,
    paragraphs: List<String>,
    confirm: String,
    onConfirm: () -> Unit,
    dismiss: String,
    onDismiss: () -> Unit,
    onClose: () -> Unit = onDismiss,
    confirmColor: Color = Halte.palette.primary,
) {
    val p = Halte.palette
    AlertDialog(
        onDismissRequest = onClose,
        shape = HalteShapes.card,
        containerColor = p.card,
        title = { Text(title, style = Halte.type.title, color = p.ink) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                paragraphs.forEach { Text(it, style = Halte.type.body, color = p.inkMuted) }
            }
        },
        confirmButton = {
            TextButton(onConfirm, Modifier.heightIn(min = 48.dp)) { Text(confirm, style = Halte.type.label, color = confirmColor) }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text(dismiss, style = Halte.type.label, color = p.ink) }
        },
    )
}

/** The rule as the user would tell it. [shortsName] is null when short videos cannot be blocked. */
private fun ruleSentence(label: String, rule: AppRule, shortsName: String?): String {
    if (!rule.enabled) return "En pause : $label s'ouvre normalement. Tes réglages sont gardés."

    val challenges = rule.challengeList.distinct()
    val exercise = when {
        challenges.size > 1 -> "un défi au hasard (" + joinWith(challenges.map { challengeText(it, rule) }, " ou ") + ")"
        // Zero seconds of breathing alone means no waiting at all.
        challenges.single() == Challenge.BREATH && rule.timerSeconds == 0 -> null
        else -> challengeText(challenges.single(), rule)
    }
    val before = listOfNotNull(
        exercise,
        "une question".takeIf { rule.hasQuestion },
        "« Es-tu sûr ? »".takeIf { rule.confirmBeforeOpen },
    )
    return buildList {
        add(if (before.isEmpty()) "$label s'ouvre sans pause." else "Avant d'ouvrir $label : ${joinWith(before, ", puis ")}.")
        when {
            rule.askDuration -> add(if (before.isEmpty()) "Tu choisis ta durée." else "Ensuite, tu choisis ta durée.")
            rule.interruptMinutes == 1 -> add("Halte revient chaque minute.")
            rule.interruptMinutes > 1 -> add("Halte revient toutes les ${rule.interruptMinutes} min.")
        }
        if (rule.blockShorts && shortsName != null) add("Pas de $shortsName.")
        if (rule.hideFeed && shortsName != null) add("Pas de fil suggéré.")
        if (rule.dailyLimitMinutes > 0) add("${formatDuration(rule.dailyLimitMinutes * 60_000L)} par jour au plus.")
    }.joinToString(" ")
}

private fun challengeText(challenge: Challenge, rule: AppRule) = when (challenge) {
    Challenge.BREATH -> if (rule.timerSeconds == 0) "respirer" else "respirer ${rule.timerSeconds} s"
    Challenge.SHAKE -> "secouer le téléphone"
    Challenge.MEMORY -> "un jeu de mémoire"
    Challenge.GRATITUDE -> "un moment de gratitude"
}

/** "a", "a[last]b", "a, b[last]c". */
private fun joinWith(parts: List<String>, last: String) =
    if (parts.size < 2) parts.joinToString() else parts.dropLast(1).joinToString(", ") + last + parts.last()
