package app.halte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.halte.data.Idea
import app.halte.ui.components.AppIcon
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.IconTile
import app.halte.ui.components.LabeledField
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.theme.Halte

/** What fits on one row of the pause. */
const val MAX_INSTEAD = 4

/** Things to do instead, shared by every app. One is picked at random at each interruption. */
@Composable
fun IdeasScreen(ideas: List<Idea>, onAdd: (String) -> Unit, onRemove: (Idea) -> Unit, onBack: () -> Unit,
    instead: List<InstalledApp>, onPickApp: () -> Unit, onRemoveApp: (String) -> Unit,
) {
    val p = Halte.palette
    var text by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().background(p.page).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", onBack)

        HalteCard(color = p.sun) {
            IconTile(Icons.Rounded.Lightbulb, container = p.onSun, tint = p.sun)
            Spacer(Modifier.height(14.dp))
            Text("À faire plutôt", style = Halte.type.headline, color = p.onSun)
            Spacer(Modifier.height(6.dp))
            Text(
                "Quand Halte t'interrompt, il te propose une de ces idées au hasard. Pendant la pause, il te propose aussi les apps que tu choisis ici.",
                style = Halte.type.body,
                color = p.onSun,
            )
        }

        HalteCard {
            Text("Apps à ouvrir à la place", style = Halte.type.title, color = p.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                if (instead.isEmpty()) "Un livre, de la musique, un podcast… Elles s'affichent pendant que tu respires."
                else "Elles s'affichent pendant que tu respires.",
                style = Halte.type.body, color = p.inkMuted,
            )
            Spacer(Modifier.height(8.dp))
            instead.forEach { app ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app.icon, size = 44.dp, disc = p.cardMuted)
                    Spacer(Modifier.width(12.dp))
                    Text(app.label, style = Halte.type.label, color = p.ink, modifier = Modifier.weight(1f))
                    CircleIconButton(
                        Icons.Rounded.Close, "Enlever ${app.label}", { onRemoveApp(app.packageName) },
                        container = p.cardMuted, size = 48.dp,
                    )
                }
            }
            if (instead.size < MAX_INSTEAD) {
                Spacer(Modifier.height(6.dp))
                PillButton("Choisir une app", onPickApp, Modifier.fillMaxWidth(), kind = PillKind.Soft, icon = Icons.Rounded.Add)
            }
        }

        HalteCard {
            LabeledField(
                label = "Nouvelle idée",
                value = text,
                onValueChange = { text = it },
                placeholder = "Sortir marcher dix minutes",
            )
            Spacer(Modifier.height(14.dp))
            PillButton(
                "Ajouter",
                onClick = { onAdd(text.trim()); text = "" },
                icon = Icons.Rounded.Add,
                enabled = text.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HalteCard {
            if (ideas.isEmpty()) {
                Text(
                    "Aucune idée pour l'instant. Sans idée, l'interruption affiche seulement « Respire. »",
                    style = Halte.type.body,
                    color = p.inkMuted,
                )
            } else {
                Text(if (ideas.size == 1) "1 idée" else "${ideas.size} idées", style = Halte.type.title, color = p.ink)
                Spacer(Modifier.height(6.dp))
            }
            ideas.forEachIndexed { i, idea ->
                if (i > 0) HorizontalDivider(color = p.cardMuted)
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(idea.text, style = Halte.type.body, color = p.ink, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    CircleIconButton(
                        Icons.Rounded.Close, "Supprimer « ${idea.text} »", { onRemove(idea) },
                        container = p.cardMuted, size = 48.dp,
                    )
                }
            }
        }
    }
}
