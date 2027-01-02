package app.halte.friction

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.halte.ui.components.AppIcon
import app.halte.ui.components.PillKind
import app.halte.ui.components.foothills
import app.halte.ui.components.pressScale
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteShapes

/** What every pause has in common: the app on top, the way out at the bottom, one thing in between. */
@Composable
internal fun PauseFrame(
    icon: ImageBitmap?,
    title: String,
    subtitle: String?,
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val p = Halte.palette
    Column(
        Modifier.fillMaxSize().foothills().safeDrawingPadding().imePadding()
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                AppIcon(icon, size = 56.dp)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = Halte.type.title, color = p.ink)
                if (subtitle != null) Text(subtitle, style = Halte.type.bodySmall, color = p.pageMuted)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
        Spacer(Modifier.height(12.dp))
        actions()
    }
}

/** Centred when there is room, scrolls when there is not. */
@Composable
internal fun PauseColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        content = content,
    )
}

/** Like PillButton, but a long label wraps: answers are written by the user, and nothing here may be cut. */
@Composable
internal fun PauseButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    kind: PillKind = PillKind.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val p = Halte.palette
    val (bg, fg) = when (kind) {
        PillKind.Primary -> p.primary to p.onPrimary
        PillKind.Cream -> p.card to p.ink
        PillKind.Soft -> p.cardMuted to p.ink
        PillKind.Ghost -> Color.Transparent to p.ink
        PillKind.Accent -> p.accent to p.onAccent
    }
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = HalteShapes.pill,
        color = if (enabled) bg else bg.copy(alpha = 0.45f),
        contentColor = if (enabled) fg else fg.copy(alpha = 0.6f),
        interactionSource = interaction,
        modifier = modifier.pressScale(interaction).heightIn(min = 56.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                style = Halte.type.label.copy(fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/**
 * The doorway. Light rises in it from the ground as [level] goes from 0 to 1.
 * Even at 0 the light is tall enough to hold what is written on it.
 */
@Composable
internal fun Arch(level: () -> Float = { 1f }, content: @Composable BoxScope.() -> Unit) {
    val p = Halte.palette
    Box(
        Modifier.size(width = 208.dp, height = 232.dp).background(p.cardMuted, HalteShapes.arch),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier.matchParentSize()
                .graphicsLayer {
                    val scale = 0.75f + 0.25f * level().coerceIn(0f, 1f)
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .background(p.sun, HalteShapes.arch)
        )
        Box(Modifier.padding(bottom = 44.dp), content = content)
    }
}

/** Big number for [Arch]. Always said in words next to it, so it is silent and its size is capped to stay inside. */
@Composable
internal fun ArchNumber(text: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))
    ) {
        Text(
            text,
            style = Halte.type.display,
            color = Halte.palette.onSun,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
internal fun Headline(text: String) {
    Text(text, style = Halte.type.headline, color = Halte.palette.ink, textAlign = TextAlign.Center)
}

@Composable
internal fun Detail(text: String) {
    Text(text, style = Halte.type.body, color = Halte.palette.pageMuted, textAlign = TextAlign.Center)
}

@Composable
internal fun Celebrate(abandonedToday: Int) {
    val p = Halte.palette
    Box(Modifier.fillMaxSize().background(p.good).safeDrawingPadding().padding(horizontal = 32.dp)) {
        PauseColumn {
            Arch {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = p.onSun,
                    modifier = Modifier.padding(bottom = 8.dp).size(88.dp),
                )
            }
            Spacer(Modifier.height(28.dp))
            Column(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Bien joué.", style = Halte.type.headline, color = p.onGood, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (abandonedToday > 1) "Tu as renoncé $abandonedToday fois aujourd'hui."
                    else "Premier renoncement de la journée.",
                    style = Halte.type.body,
                    color = p.onGood,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
