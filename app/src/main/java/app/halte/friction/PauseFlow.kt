package app.halte.friction

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.halte.data.AppRule
import app.halte.data.Challenge
import app.halte.data.Lock
import app.halte.data.formatDuration
import app.halte.data.formatStay
import app.halte.data.ordinal
import app.halte.data.stays
import app.halte.shortcuts.Shortcut
import app.halte.ui.components.HalteCard
import app.halte.ui.components.LabeledField
import app.halte.ui.components.PillKind
import app.halte.ui.theme.Halte

internal class PauseData(val rule: AppRule, val attemptToday: Int, val shortcuts: List<Shortcut>, val lock: Lock?)

/**
 * Minutes before interrupting when the user did not choose them. Someone who wants to be asked for a duration
 * still gets a limit when they skip the question with a shortcut.
 */
internal val AppRule.sessionMinutes: Int
    get() = if (interruptMinutes > 0) interruptMinutes else if (askDuration) 5 else 0

private enum class Step { CHALLENGE, QUESTION, CONFIRM }

/** [data] is null for the instant it takes to read the rule: the app and the way out show at once. */
@Composable
internal fun PauseFlow(
    label: String,
    icon: ImageBitmap?,
    data: PauseData?,
    usageTodayMs: Long?,
    /** Comes a moment later: the pause never waits for it. */
    instead: List<InsteadApp>,
    onAnswer: (String) -> Unit,
    onGratitude: (String) -> Unit,
    onOpen: (minutes: Int, chosen: Boolean, shortcut: Shortcut?) -> Unit,
    onInstead: (String) -> Unit,
    onAbandon: () -> Unit,
) {
    PauseFrame(
        icon = icon,
        title = "Ouvrir $label\u00A0?",
        subtitle = data?.let { "${ordinal(it.attemptToday)} tentative aujourd'hui" },
        actions = { PauseButton("Je n'ouvre pas", onClick = onAbandon) },
    ) {
        if (data != null) Steps(label, data, usageTodayMs, instead, onAnswer, onGratitude, onOpen, onInstead)
    }
}

@Composable
private fun Steps(
    label: String,
    data: PauseData,
    usageTodayMs: Long?,
    instead: List<InsteadApp>,
    onAnswer: (String) -> Unit,
    onGratitude: (String) -> Unit,
    onOpen: (minutes: Int, chosen: Boolean, shortcut: Shortcut?) -> Unit,
    onInstead: (String) -> Unit,
) {
    val rule = data.rule
    val context = LocalContext.current
    // Saved, so turning the phone does not deal another challenge.
    val picked = rememberSaveable { pickChallenge(rule, context)?.name.orEmpty() }
    val challenge = Challenge.entries.firstOrNull { it.name == picked }
    var waitInstead by rememberSaveable { mutableStateOf(false) }
    var index by rememberSaveable { mutableIntStateOf(0) }

    val steps = remember(rule, challenge) {
        buildList {
            if (challenge != null) add(Step.CHALLENGE)
            if (rule.hasQuestion) add(Step.QUESTION)
            if (rule.confirmBeforeOpen || rule.askDuration) add(Step.CONFIRM)
        }
    }
    if (steps.isEmpty()) {
        LaunchedEffect(Unit) { onOpen(rule.sessionMinutes, false, null) }
        return
    }
    // A step on its way out can still be tapped: only the current one may move on.
    val leave: (Int) -> Unit = { from ->
        if (from == index) {
            if (from + 1 < steps.size) index = from + 1 else onOpen(rule.sessionMinutes, false, null)
        }
    }

    AnimatedContent(
        targetState = index.coerceAtMost(steps.lastIndex),
        transitionSpec = {
            (fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 8 }) togetherWith fadeOut(tween(160))
        },
        modifier = Modifier.fillMaxSize(),
        label = "step",
    ) { at ->
        when (steps[at]) {
            Step.CHALLENGE -> ChallengeStep(
                challenge = challenge ?: Challenge.BREATH,
                label = label,
                timerSeconds = rule.timerSeconds,
                waitInstead = waitInstead,
                onWaitInstead = { waitInstead = true },
                instead = instead,
                onInstead = onInstead,
                onGratitude = { if (at == index) onGratitude(it) },
                onDone = { leave(at) },
            )
            Step.QUESTION -> QuestionStep(rule.question, rule.options) {
                if (at == index) onAnswer(it)
                leave(at)
            }
            Step.CONFIRM -> ConfirmStep(label, data, usageTodayMs, onOpen)
        }
    }
}

@Composable
private fun QuestionStep(question: String, options: List<String>, onAnswered: (String) -> Unit) = PauseColumn {
    HalteCard {
        Text(question, style = Halte.type.headline, color = Halte.palette.ink)
        Spacer(Modifier.height(20.dp))
        if (options.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option ->
                    PauseButton(option, onClick = { onAnswered(option) }, kind = PillKind.Soft)
                }
            }
        } else {
            var text by rememberSaveable { mutableStateOf("") }
            LabeledField(
                label = "Ta réponse",
                value = text,
                onValueChange = { text = it },
                placeholder = "Sois honnête avec toi",
                singleLine = false,
            )
            Spacer(Modifier.height(16.dp))
            PauseButton(
                "Continuer",
                onClick = { onAnswered(text.trim()) },
                kind = PillKind.Soft,
                enabled = text.isNotBlank(),
            )
        }
    }
}

@Composable
private fun ConfirmStep(
    label: String,
    data: PauseData,
    usageTodayMs: Long?,
    onOpen: (minutes: Int, chosen: Boolean, shortcut: Shortcut?) -> Unit,
) = PauseColumn {
    val rule = data.rule
    val howLong = "Tu y vas pour combien de temps\u00A0?"

    if (rule.confirmBeforeOpen) {
        // When room is short the choices matter more than the big number, which the text repeats anyway.
        if (LocalConfiguration.current.screenHeightDp >= 740 && data.shortcuts.isEmpty()) {
            Arch { ArchNumber("${data.attemptToday}") }
            Spacer(Modifier.height(20.dp))
        }
        Headline("Es-tu sûr de vouloir ouvrir $label\u00A0?")
        Spacer(Modifier.height(8.dp))
        Detail(
            buildString {
                append("C'est la ${ordinal(data.attemptToday)} fois que tu essaies aujourd'hui.")
                if (usageTodayMs != null && usageTodayMs >= 60_000) {
                    append(" Tu y as déjà passé ${formatDuration(usageTodayMs)}.")
                }
            }
        )
    } else {
        Headline(howLong)
    }

    if (data.shortcuts.isNotEmpty()) {
        ChoiceTitle("Aller direct à…")
        // Two columns would break long words in large text.
        ChoiceGrid(data.shortcuts, columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2) { shortcut, modifier ->
            PauseButton(
                shortcut.label,
                onClick = { onOpen(rule.sessionMinutes, false, shortcut) },
                modifier = modifier,
                kind = PillKind.Cream,
                icon = shortcut.icon,
            )
        }
    }

    if (rule.askDuration) {
        if (rule.confirmBeforeOpen) ChoiceTitle(howLong)
        else if (data.shortcuts.isNotEmpty()) ChoiceTitle("Ou ouvrir pour…")
        else Spacer(Modifier.height(20.dp))
        ChoiceGrid(stays(rule), columns = 2) { minutes, modifier ->
            PauseButton(
                formatStay(minutes),
                onClick = { onOpen(minutes, true, null) },
                modifier = modifier,
                kind = PillKind.Cream,
            )
        }
    } else {
        Spacer(Modifier.height(16.dp))
        PauseButton(
            "Ouvrir quand même",
            onClick = { onOpen(rule.sessionMinutes, false, null) },
            kind = PillKind.Ghost,
        )
    }
}

@Composable
private fun ChoiceTitle(text: String) {
    Spacer(Modifier.height(20.dp))
    Text(
        text,
        style = Halte.type.title,
        color = Halte.palette.ink,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun <T> ChoiceGrid(items: List<T>, columns: Int, item: @Composable (T, Modifier) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(columns).forEach { row ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { item(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}
