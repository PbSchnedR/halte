package app.halte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.halte.data.Gratitude
import app.halte.data.formatHour
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.IconTile
import app.halte.ui.theme.Halte
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything the user wrote for the gratitude challenge, latest first. */
@Composable
fun JournalScreen(entries: List<Gratitude>, onRemove: (Gratitude) -> Unit, onBack: () -> Unit) {
    val p = Halte.palette
    val zone = ZoneId.systemDefault()
    val days = remember(entries, zone) {
        entries.groupBy { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() }.toList()
    }
    var removing by remember { mutableStateOf<Gratitude?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().background(p.page).safeDrawingPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", onBack)
        }
        item {
            HalteCard(color = p.sun) {
                IconTile(Icons.Rounded.Favorite, container = p.onSun, tint = p.sun)
                Spacer(Modifier.height(14.dp))
                Text(
                    "Tes bonnes choses", style = Halte.type.headline, color = p.onSun,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (entries.isEmpty()) "Ce que tu écriras pendant le défi Gratitude s'affichera ici."
                    else "Ce que tu as écrit pendant le défi Gratitude. Ça reste sur ce téléphone.",
                    style = Halte.type.body,
                    color = p.onSun,
                )
            }
        }
        items(days, key = { it.first.toEpochDay() }) { (day, written) ->
            HalteCard {
                Text(dayTitle(day), style = Halte.type.title, color = p.ink, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(6.dp))
                written.forEachIndexed { i, entry ->
                    if (i > 0) HorizontalDivider(color = p.cardMuted)
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.text, style = Halte.type.body, color = p.ink)
                            val at = Instant.ofEpochMilli(entry.timestamp).atZone(zone)
                            Text(formatHour(at.hour * 60 + at.minute), style = Halte.type.bodySmall, color = p.inkMuted)
                        }
                        Spacer(Modifier.width(12.dp))
                        CircleIconButton(
                            Icons.Rounded.Close, "Supprimer « ${entry.text} »", { removing = entry },
                            container = p.cardMuted, size = 48.dp,
                        )
                    }
                }
            }
        }
    }

    removing?.let { entry ->
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = p.card,
            title = { Text("Supprimer cette note\u00A0?", style = Halte.type.title, color = p.ink) },
            text = { Text("« ${entry.text} »", style = Halte.type.body, color = p.inkMuted) },
            confirmButton = {
                TextButton({ onRemove(entry); removing = null }) {
                    Text("Supprimer", style = Halte.type.label, color = p.danger)
                }
            },
            dismissButton = {
                TextButton({ removing = null }) { Text("Garder", style = Halte.type.label, color = p.ink) }
            },
        )
    }
}

/** "Aujourd'hui", "Hier", "Lundi 4 janvier", with the year once it is another one. */
private fun dayTitle(day: LocalDate, today: LocalDate = LocalDate.now()): String = when (day) {
    today -> "Aujourd'hui"
    today.minusDays(1) -> "Hier"
    else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEEE d MMMM" else "EEEE d MMMM yyyy", Locale.FRENCH))
        .replaceFirstChar { it.uppercase() }
}
