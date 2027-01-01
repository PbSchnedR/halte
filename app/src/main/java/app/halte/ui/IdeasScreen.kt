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
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.HalteCard
import app.halte.ui.components.IconTile
import app.halte.ui.components.LabeledField
import app.halte.ui.components.PillButton
import app.halte.ui.theme.Halte

/** Things to do instead, shared by every app. One is picked at random at each interruption. */
@Composable
fun IdeasScreen(ideas: List<Idea>, onAdd: (String) -> Unit, onRemove: (Idea) -> Unit, onBack: () -> Unit) {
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
                "Quand Halte t'interrompt, il te propose une de ces idées au hasard. La liste sert pour toutes tes apps.",
                style = Halte.type.body,
                color = p.onSun,
            )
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
