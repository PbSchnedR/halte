package app.halte.friction

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import app.halte.data.HalteDao
import app.halte.data.Lock
import app.halte.data.Protection
import app.halte.data.formatMoment
import app.halte.ui.appLabel
import app.halte.ui.components.AppIcon
import app.halte.ui.loadIcon
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteShapes

/** An app the user would rather open. */
internal class InsteadApp(val packageName: String, val label: String, val icon: ImageBitmap?)

/** Those still installed, and not guarded themselves: one pause must not lead to another. Call off the main thread. */
internal suspend fun insteadApps(context: Context, dao: HalteDao, protection: Protection): List<InsteadApp> =
    protection.insteadApps
        .filter { context.packageManager.getLaunchIntentForPackage(it) != null && dao.getRule(it)?.enabled != true }
        .map { InsteadApp(it, appLabel(context, it), loadIcon(context, it)) }

@Composable
internal fun InsteadRow(apps: List<InsteadApp>, onOpen: (String) -> Unit) {
    if (apps.isEmpty()) return
    val p = Halte.palette
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Ou ouvre plutôt", style = Halte.type.title, color = p.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            apps.forEach { app ->
                Column(
                    Modifier.weight(1f, fill = false).clip(HalteShapes.tile)
                        .clickable(role = Role.Button) { onOpen(app.packageName) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppIcon(app.icon, size = 56.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        app.label, style = Halte.type.bodySmall, color = p.ink, textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The app is closed for now: no question, no way in. */
@Composable
internal fun LockedScreen(
    label: String,
    icon: ImageBitmap?,
    lock: Lock,
    limitMinutes: Int,
    instead: List<InsteadApp>,
    onInstead: (String) -> Unit,
    onQuit: () -> Unit,
) {
    PauseFrame(icon = icon, title = label, subtitle = null, actions = { PauseButton("D'accord", onClick = onQuit) }) {
        PauseColumn {
            Arch {
                Icon(
                    when (lock.why) {
                        Lock.Why.FOCUS -> Icons.Rounded.SelfImprovement
                        Lock.Why.REST -> Icons.Rounded.Bedtime
                        Lock.Why.LIMIT -> Icons.Rounded.HourglassBottom
                    },
                    contentDescription = null,
                    tint = Halte.palette.onSun,
                    modifier = Modifier.padding(bottom = 8.dp).size(88.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
            Headline(
                when (lock.why) {
                    Lock.Why.FOCUS -> "Tu es en session focus"
                    Lock.Why.REST -> "C'est l'heure du repos"
                    Lock.Why.LIMIT -> "C'est fini pour aujourd'hui"
                }
            )
            Spacer(Modifier.height(8.dp))
            Detail(
                if (lock.why == Lock.Why.LIMIT) "Tes $limitMinutes min sur $label sont passées. À demain."
                else "$label rouvre ${formatMoment(lock.until)}."
            )
            InsteadRow(instead, onInstead)
        }
    }
}
