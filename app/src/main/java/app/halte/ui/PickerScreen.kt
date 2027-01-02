package app.halte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.halte.ui.components.AppIcon
import app.halte.ui.components.CircleIconButton
import app.halte.ui.components.IconTile
import app.halte.ui.components.LabeledField
import app.halte.ui.theme.Halte

@Composable
fun PickerScreen(
    apps: List<InstalledApp>?,
    guarded: Set<String>,
    onPick: (String) -> Unit,
    onBack: () -> Unit,
    title: String = "Ajouter une app",
    allTaken: String = "Toutes tes apps sont déjà surveillées.",
    example: String = "Instagram, TikTok, YouTube…",
) {
    val p = Halte.palette
    var filter by rememberSaveable { mutableStateOf("") }

    // Top inset only: the sheet runs under the navigation bar, the list pads itself.
    Column(Modifier.fillMaxSize().background(p.page).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", onBack)
            Spacer(Modifier.width(14.dp))
            Text(title, style = Halte.type.headline, color = p.ink, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))

        // Sheet holding the search and the list.
        Column(
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(p.card)
                .padding(top = 20.dp),
        ) {
            Box(Modifier.padding(horizontal = 20.dp)) {
                LabeledField(
                    label = "Rechercher",
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = example,
                )
            }
            Spacer(Modifier.height(8.dp))

            if (apps == null) {
                // Skeleton rows while the app list loads.
                repeat(6) {
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(p.cardMuted))
                        Spacer(Modifier.width(14.dp))
                        Box(Modifier.height(16.dp).width(140.dp).clip(CircleShape).background(p.cardMuted))
                    }
                }
                return@Column
            }

            val shown = apps.filter {
                it.packageName !in guarded && (filter.isBlank() || it.label.contains(filter.trim(), ignoreCase = true))
            }
            if (shown.isEmpty()) {
                Text(
                    if (filter.isBlank()) allTaken else "Aucune app ne correspond à « ${filter.trim()} ».",
                    style = Halte.type.body,
                    color = p.inkMuted,
                    modifier = Modifier.padding(20.dp),
                )
            }
            LazyColumn(
                contentPadding = WindowInsets.navigationBars.asPaddingValues(),
            ) {
                items(shown, key = { it.packageName }) { app ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { onPick(app.packageName) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app.icon, size = 48.dp, disc = p.cardMuted)
                        Spacer(Modifier.width(14.dp))
                        Text(app.label, style = Halte.type.label, color = p.ink, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        IconTile(Icons.Rounded.Add, container = p.primary, tint = p.onPrimary, size = 32.dp)
                    }
                }
            }
        }
    }
}
