package app.halte.ui

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import app.halte.Diagnostics
import app.halte.ui.theme.HalteShapes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.halte.setup.CheckLevel
import app.halte.setup.CheckStatus
import app.halte.setup.SetupCheck
import app.halte.setup.blocking
import app.halte.setup.needsAttention
import app.halte.ui.components.Chip
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.theme.Halte

/** Phone settings Halte depends on, each with its live status and a button to the right system page. */
@Composable
fun SetupScreen(checks: List<SetupCheck>, onBack: () -> Unit) {
    val p = Halte.palette
    val context = LocalContext.current
    val blocking = checks.blocking.size
    val attention = checks.needsAttention.size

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
        Text(
            when {
                blocking > 0 -> "Halte ne peut pas encore se déclencher. Règle les points marqués « Obligatoire », puis reviens ici : la liste se met à jour toute seule."
                attention > 0 -> "Halte fonctionne. Les points restants évitent qu'il s'arrête sans prévenir."
                else -> "Tout est en ordre. Ouvre une app surveillée pour voir la pause."
            },
            style = Halte.type.body,
            color = p.pageMuted,
        )

        checks.forEach { check -> CheckCard(check) { check.action(context) } }

        DiagnosticCard(checks)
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
                    checks.forEach { appendLine("${it.id}: ${it.status}") }
                    appendLine()
                    append(errors ?: "Aucune erreur enregistrée.")
                }
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Diagnostic Halte", report))
                copied = true
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (errors != null) {
            Spacer(Modifier.height(8.dp))
            PillButton(
                "Effacer les erreurs",
                onClick = { Diagnostics.clear(context); errors = null },
                kind = PillKind.Soft,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CheckCard(check: SetupCheck, onAction: () -> Unit) {
    val p = Halte.palette
    val (disc, glyph, tint) = when (check.status) {
        CheckStatus.OK -> Triple(p.primary, Icons.Rounded.Check, p.onPrimary)
        CheckStatus.MISSING ->
            if (check.level == CheckLevel.OPTIONAL) Triple(p.cardMuted, Icons.Rounded.PriorityHigh, p.inkMuted)
            else Triple(p.accent, Icons.Rounded.PriorityHigh, p.onAccent)
        CheckStatus.UNKNOWN -> Triple(p.cardMuted, Icons.Rounded.QuestionMark, p.ink)
    }
    HalteCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(disc), contentAlignment = Alignment.Center) {
                Icon(glyph, contentDescription = statusLabel(check.status), tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(check.title, style = Halte.type.title)
                Spacer(Modifier.height(4.dp))
                Chip(
                    when (check.level) {
                        CheckLevel.REQUIRED -> "Obligatoire"
                        CheckLevel.RECOMMENDED -> "Recommandé"
                        CheckLevel.OPTIONAL -> "Optionnel"
                    } + " · " + statusLabel(check.status)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(check.body, style = Halte.type.bodySmall, color = p.inkMuted)
        if (check.status != CheckStatus.OK) {
            Spacer(Modifier.height(14.dp))
            PillButton(
                check.actionLabel,
                onAction,
                kind = if (check.level == CheckLevel.REQUIRED && check.status == CheckStatus.MISSING) PillKind.Accent else PillKind.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun statusLabel(status: CheckStatus) = when (status) {
    CheckStatus.OK -> "OK"
    CheckStatus.MISSING -> "à faire"
    CheckStatus.UNKNOWN -> "à vérifier"
}
