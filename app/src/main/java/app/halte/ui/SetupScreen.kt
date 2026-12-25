package app.halte.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.halte.Diagnostics
import app.halte.setup.CheckLevel
import app.halte.setup.CheckStatus
import app.halte.setup.SetupCheck
import app.halte.setup.SetupChecks
import app.halte.ui.components.Chip
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteShapes

/**
 * Walks the user through the phone settings Halte depends on, one at a time and in the order they should be
 * done. The checks are re-read every time the user comes back from a system page, so the guide moves on by itself.
 */
@Composable
fun SetupScreen(checks: List<SetupCheck>, onBack: () -> Unit, onRefresh: () -> Unit) {
    val p = Halte.palette
    val context = LocalContext.current
    /** A step the user picked in the list, to redo or look at it out of order. */
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var skippedOptional by rememberSaveable { mutableStateOf(false) }

    val steps = checks.filter { it.level != CheckLevel.OPTIONAL }
    val doneCount = steps.count { it.done }
    val focus = checks.firstOrNull { it.id == picked && !it.done }
        ?: steps.firstOrNull { !it.done }
        ?: checks.firstOrNull { it.level == CheckLevel.OPTIONAL && !it.done && !skippedOptional }

    Column(
        Modifier.fillMaxSize().background(p.page).safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", onBack)
            Spacer(Modifier.width(14.dp))
            Text("Réglages du téléphone", style = Halte.type.headline, color = p.ink)
        }

        Progress(steps, focus)
        Text(
            when {
                focus == null || focus.level == CheckLevel.OPTIONAL -> "Tout est réglé."
                else -> "Étape ${steps.indexOf(focus) + 1} sur ${steps.size}. Fais-la, reviens ici : Halte vérifie tout seul et passe à la suite."
            },
            style = Halte.type.body,
            color = p.pageMuted,
        )

        AnimatedContent(
            targetState = focus,
            contentKey = { it?.id to it?.done },
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            label = "step",
        ) { step ->
            if (step == null) {
                DoneCard(onBack)
            } else {
                StepCard(
                    check = step,
                    number = steps.indexOf(step).takeIf { it >= 0 }?.plus(1),
                    onAction = { step.action(context) },
                    onConfirm = {
                        SetupChecks.confirm(context, step.id)
                        picked = null
                        onRefresh()
                    },
                    onSkip = { skippedOptional = true },
                )
            }
        }

        AllChecks(checks, current = focus?.id) { picked = it }

        UpdateCard()

        DiagnosticCard(checks)
    }
}

/** Opens the latest APK in the browser: Halte itself has no Internet access. */
@Composable
private fun UpdateCard() {
    val p = Halte.palette
    val context = LocalContext.current
    HalteCard {
        Text("Mettre à jour Halte", style = Halte.type.title)
        Spacer(Modifier.height(4.dp))
        Text(
            "Télécharge la dernière version dans ton navigateur, puis ouvre le fichier et touche « Mettre à jour ». " +
                "Ne désinstalle pas Halte avant : tu garderas tes réglages et tes stats.",
            style = Halte.type.bodySmall,
            color = p.inkMuted,
        )
        Spacer(Modifier.height(14.dp))
        PillButton(
            "Télécharger la dernière version",
            onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LATEST_APK))) }
            },
            kind = PillKind.Soft,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private const val LATEST_APK = "https://github.com/PbSchnedR/halte/releases/latest/download/halte.apk"

/** One segment per step that matters; filled once done. */
@Composable
private fun Progress(steps: List<SetupCheck>, focus: SetupCheck?) {
    val p = Halte.palette
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        steps.forEach { step ->
            val color = when {
                step.done -> p.card
                step == focus -> p.card.copy(alpha = 0.45f)
                else -> p.ink.copy(alpha = 0.12f)
            }
            Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun StepCard(
    check: SetupCheck,
    number: Int?,
    onAction: () -> Unit,
    onConfirm: () -> Unit,
    onSkip: () -> Unit,
) {
    val p = Halte.palette
    val urgent = check.level == CheckLevel.REQUIRED && check.status == CheckStatus.MISSING
    HalteCard {
        Chip(levelLabel(check.level) + if (number != null) " · étape $number" else "")
        Spacer(Modifier.height(10.dp))
        Text(check.title, style = Halte.type.headline.copy(fontSize = 24.sp, lineHeight = 29.sp))
        Spacer(Modifier.height(8.dp))
        Text(check.body, style = Halte.type.body, color = p.inkMuted)
        if (check.steps.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                check.steps.forEachIndexed { i, text -> Instruction(i + 1, text) }
            }
        }
        Spacer(Modifier.height(18.dp))
        PillButton(
            check.actionLabel,
            onAction,
            kind = if (urgent) PillKind.Accent else PillKind.Primary,
            icon = Icons.AutoMirrored.Rounded.ArrowForward,
            modifier = Modifier.fillMaxWidth(),
        )
        if (check.status == CheckStatus.UNKNOWN) {
            // Halte cannot read this setting: without this the guide would stay stuck on it forever.
            Spacer(Modifier.height(8.dp))
            PillButton("C'est fait", onConfirm, kind = PillKind.Soft, icon = Icons.Rounded.Check, modifier = Modifier.fillMaxWidth())
        }
        if (check.level == CheckLevel.OPTIONAL) {
            Spacer(Modifier.height(8.dp))
            PillButton("Plus tard", onSkip, kind = PillKind.Ghost, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Instruction(n: Int, text: String) {
    val p = Halte.palette
    Row {
        Box(Modifier.size(26.dp).clip(CircleShape).background(p.cardMuted), contentAlignment = Alignment.Center) {
            Text("$n", style = Halte.type.bodySmall, color = p.ink)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = Halte.type.body, color = p.ink, modifier = Modifier.padding(top = 2.dp).weight(1f))
    }
}

@Composable
private fun DoneCard(onBack: () -> Unit) {
    val p = Halte.palette
    HalteCard {
        Box(Modifier.size(48.dp).clip(CircleShape).background(p.primary), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = p.onPrimary, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("Tout est prêt.", style = Halte.type.headline.copy(fontSize = 24.sp, lineHeight = 29.sp))
        Spacer(Modifier.height(6.dp))
        Text("Ouvre une app surveillée : la pause doit apparaître.", style = Halte.type.body, color = p.inkMuted)
        if (SetupChecks.isXiaomi) {
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().clip(HalteShapes.input).background(p.cardMuted).padding(14.dp),
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = p.ink, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Dernier conseil : dans les apps récentes, appuie longuement sur Halte puis sur le cadenas. " +
                        "« Tout effacer » ne la fermera plus.",
                    style = Halte.type.bodySmall,
                    color = p.ink,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        PillButton("Retour à l'accueil", onBack, modifier = Modifier.fillMaxWidth())
    }
}

/** Every check with its status; tapping one that is not done shows its steps. */
@Composable
private fun AllChecks(checks: List<SetupCheck>, current: String?, onPick: (String) -> Unit) {
    val p = Halte.palette
    HalteCard {
        Text("Tous les réglages", style = Halte.type.title)
        Spacer(Modifier.height(6.dp))
        checks.forEach { check ->
            val (disc, glyph, tint) = when {
                check.done -> Triple(p.primary, Icons.Rounded.Check, p.onPrimary)
                check.status == CheckStatus.UNKNOWN -> Triple(p.cardMuted, Icons.Rounded.QuestionMark, p.ink)
                check.level == CheckLevel.OPTIONAL -> Triple(p.cardMuted, Icons.Rounded.PriorityHigh, p.inkMuted)
                else -> Triple(p.accent, Icons.Rounded.PriorityHigh, p.onAccent)
            }
            Row(
                Modifier.fillMaxWidth().clip(HalteShapes.input)
                    .clickable(enabled = !check.done) { onPick(check.id) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(disc), contentAlignment = Alignment.Center) {
                    Icon(glyph, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(check.title, style = Halte.type.label, color = p.ink)
                    Text(
                        levelLabel(check.level) + " · " + statusLabel(check),
                        style = Halte.type.bodySmall,
                        color = p.inkMuted,
                    )
                }
                if (check.id == current) Chip("en cours")
            }
        }
    }
}

/** Device, status of every check and recorded errors, ready to paste in a message. */
@Composable
private fun DiagnosticCard(checks: List<SetupCheck>) {
    val p = Halte.palette
    val context = LocalContext.current
    // Re-read whenever the checks are re-run, i.e. on every return to the app.
    var errors by remember(checks) { mutableStateOf(Diagnostics.errors(context)) }
    var copied by remember { mutableStateOf(false) }
    HalteCard {
        Text("Diagnostic", style = Halte.type.title)
        Spacer(Modifier.height(4.dp))
        Text(Diagnostics.device(context), style = Halte.type.bodySmall, color = p.inkMuted)
        Spacer(Modifier.height(10.dp))
        Text(
            if (errors == null) "Aucune erreur enregistrée."
            else "Erreurs enregistrées. Copie le rapport et envoie-le pour qu'on trouve la cause.",
            style = Halte.type.bodySmall,
            color = if (errors == null) p.inkMuted else p.accent,
        )
        errors?.let {
            Spacer(Modifier.height(10.dp))
            Text(
                it.lineSequence().take(6).joinToString("\n"),
                style = Halte.type.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                color = p.ink,
                modifier = Modifier.fillMaxWidth().clip(HalteShapes.input).background(p.cardMuted).padding(12.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        PillButton(
            if (copied) "Rapport copié" else "Copier le rapport",
            onClick = {
                val report = buildString {
                    appendLine(Diagnostics.device(context))
                    checks.forEach { appendLine("${it.id}: ${it.status}${if (it.confirmed) " (confirmé)" else ""}") }
                    appendLine()
                    append(errors ?: "Aucune erreur enregistrée.")
                }
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Diagnostic Halte", report))
                copied = true
            },
            kind = PillKind.Soft,
            modifier = Modifier.fillMaxWidth(),
        )
        if (errors != null) {
            Spacer(Modifier.height(8.dp))
            PillButton(
                "Effacer les erreurs",
                onClick = { Diagnostics.clear(context); errors = null },
                kind = PillKind.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun levelLabel(level: CheckLevel) = when (level) {
    CheckLevel.REQUIRED -> "Obligatoire"
    CheckLevel.RECOMMENDED -> "Recommandé"
    CheckLevel.OPTIONAL -> "Optionnel"
}

private fun statusLabel(check: SetupCheck) = when {
    check.status == CheckStatus.OK -> "OK"
    check.confirmed -> "fait"
    check.status == CheckStatus.MISSING -> "à faire"
    else -> "à vérifier"
}
