package app.halte.friction

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import app.halte.data.formatStay
import app.halte.ui.components.PillKind
import app.halte.ui.theme.Halte

/**
 * Shown while the user is in the app: something else to do, a wait, then the choice to stop or go on.
 * [ready] is false for the instant it takes to read the rule.
 */
@Composable
internal fun InterruptionScreen(
    label: String,
    icon: ImageBitmap?,
    ready: Boolean,
    idea: String?,
    minutes: Int,
    chosenMinutes: Int?,
    timerSeconds: Int,
    /** Minutes the user may add. 0 = without a limit. */
    more: List<Int>,
    instead: List<InsteadApp>,
    onInstead: (String) -> Unit,
    onStop: () -> Unit,
    onContinue: (Int) -> Unit,
) {
    var waited by rememberSaveable { mutableStateOf(false) }
    val waiting = timerSeconds > 0 && !waited

    PauseFrame(
        icon = icon,
        title = label,
        subtitle = null,
        actions = {
            PauseButton("J'arrête là", onClick = onStop)
            if (ready && !waiting) {
                more.forEach { next ->
                    Spacer(Modifier.height(8.dp))
                    PauseButton(
                        if (next > 0) "Encore ${formatStay(next)}" else "Continuer",
                        onClick = { onContinue(next) },
                        kind = PillKind.Ghost,
                    )
                }
            }
        },
    ) {
        if (!ready) return@PauseFrame
        PauseColumn {
            if (waiting) {
                BreathArch(timerSeconds, onDone = { waited = true })
            } else {
                Arch { ArchNumber("$minutes") }
                Spacer(Modifier.height(16.dp))
                Detail(if (minutes > 1) "minutes sur $label" else "minute sur $label")
            }
            Spacer(Modifier.height(24.dp))
            Headline(idea ?: "Respire.")
            Spacer(Modifier.height(8.dp))
            Detail(
                buildString {
                    if (chosenMinutes != null) append(if (chosenMinutes < 60) "Tes $chosenMinutes min sont passées." else "${formatStay(chosenMinutes)}, c'est passé.")
                    // The total only says something more once the user has gone on for longer than planned.
                    if (chosenMinutes == null || minutes > chosenMinutes) {
                        if (isNotEmpty()) append(' ')
                        append("Ça fait ${formatStay(minutes)} que tu es sur $label.")
                    }
                    if (idea != null) append(" Et si tu faisais ça plutôt\u00A0?")
                }
            )
            InsteadRow(instead, onInstead)
        }
    }
}

/** [videos]: what the app calls its short videos, or null if unknown. */
@Composable
internal fun ShortsBlockedScreen(
    label: String,
    icon: ImageBitmap?,
    videos: String?,
    idea: String?,
    onBack: () -> Unit,
    onQuit: () -> Unit,
) {
    PauseFrame(
        icon = icon,
        title = label,
        subtitle = null,
        actions = {
            PauseButton("Retour à $label", onClick = onBack)
            Spacer(Modifier.height(8.dp))
            PauseButton("Quitter $label", onClick = onQuit, kind = PillKind.Ghost)
        },
    ) {
        PauseColumn {
            Arch {
                Icon(
                    Icons.Rounded.Block,
                    contentDescription = null,
                    tint = Halte.palette.onSun,
                    modifier = Modifier.padding(bottom = 8.dp).size(88.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
            Headline(blockedTitle(videos))
            Spacer(Modifier.height(8.dp))
            Detail("Tu as choisi de bloquer ces vidéos. Le reste de $label est toujours là.")
            if (idea != null) {
                Spacer(Modifier.height(20.dp))
                Detail("Ou sinon, une idée\u00A0: $idea")
            }
        }
    }
}

/** "Reels" and "Shorts" are plural names, "Spotlight" is not. */
private fun blockedTitle(videos: String?) = when {
    videos == null -> "Les vidéos courtes sont bloquées"
    videos.endsWith("s") -> "Les $videos sont bloqués"
    else -> "$videos est bloqué"
}
