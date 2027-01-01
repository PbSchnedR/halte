package app.halte.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteShapes

/** Physical push feedback on anything pressable. */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

enum class PillKind { Primary, Cream, Soft, Ghost, Accent }

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: PillKind = PillKind.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    horizontalPadding: Dp = 24.dp,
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
            Modifier.padding(horizontal = horizontalPadding, vertical = 8.dp),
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
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

/** Round icon button.  */
@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = Halte.palette.ink.copy(alpha = 0.08f),
    tint: Color = Halte.palette.ink,
    size: Dp = 52.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = container,
        contentColor = tint,
        interactionSource = interaction,
        modifier = modifier.pressScale(interaction).size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
fun HalteCard(
    modifier: Modifier = Modifier,
    color: Color = Halte.palette.card,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(shape = HalteShapes.card, color = color, contentColor = Halte.palette.ink, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

/** Small rounded label. [onPage] = placed on the sage page instead of a cream card. */
@Composable
fun Chip(text: String, icon: ImageVector? = null, onPage: Boolean = false, color: Color? = null, contentColor: Color? = null) {
    val p = Halte.palette
    val bg = color ?: if (onPage) p.ink.copy(alpha = 0.08f) else p.cardMuted
    val fg = contentColor ?: if (onPage) p.pageMuted else p.inkMuted
    Row(
        Modifier.clip(HalteShapes.pill).background(bg).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Halte.type.bodySmall, color = fg, maxLines = 1)
    }
}

/** App icon sitting in a cream disc. */
@Composable
fun AppIcon(icon: ImageBitmap?, size: Dp = 48.dp, disc: Color = Halte.palette.card) {
    Box(
        Modifier.size(size).clip(CircleShape).background(disc),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(size * 0.66f))
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null) {
    val p = Halte.palette
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = Halte.type.title)
            if (subtitle != null) Text(subtitle, style = Halte.type.bodySmall, color = p.inkMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = p.onPrimary,
                checkedTrackColor = p.primary,
                uncheckedThumbColor = p.inkMuted,
                uncheckedTrackColor = p.cardMuted,
                uncheckedBorderColor = p.inkMuted,
            ),
        )
    }
}

/** Label above the field, helper below: never a placeholder used as the label. */
@Composable
fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    helper: String? = null,
    singleLine: Boolean = true,
) {
    val p = Halte.palette
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = Halte.type.label, color = p.ink)
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, style = Halte.type.body, color = p.inkMuted) },
            singleLine = singleLine,
            textStyle = Halte.type.body.copy(color = p.ink),
            shape = HalteShapes.input,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = p.cardMuted,
                unfocusedContainerColor = p.cardMuted,
                focusedBorderColor = p.primary,
                unfocusedBorderColor = Color.Transparent,
                cursorColor = p.primary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (helper != null) {
            Spacer(Modifier.size(6.dp))
            Text(helper, style = Halte.type.bodySmall, color = p.inkMuted)
        }
    }
}

/** Big value with minus / plus discs. */
@Composable
fun Stepper(
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    minusIcon: ImageVector,
    plusIcon: ImageVector,
) {
    val p = Halte.palette
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CircleIconButton(minusIcon, "Moins", onMinus, container = p.cardMuted)
        Text(
            value,
            style = Halte.type.headline.copy(fontWeight = FontWeight.Medium),
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        CircleIconButton(plusIcon, "Plus", onPlus, container = p.cardMuted)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, onPage: Boolean = true) {
    Text(
        text,
        style = Halte.type.title,
        color = Halte.palette.ink,
        modifier = modifier.padding(top = 8.dp, bottom = 12.dp),
    )
}


/** One choice among a few, all visible at once (periods, durations). */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val p = Halte.palette
    Row(
        modifier.fillMaxWidth().clip(HalteShapes.pill).background(p.cardMuted).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(HalteShapes.pill)
                    .background(if (on) p.primary else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Halte.type.label, color = if (on) p.onPrimary else p.ink, maxLines = 1)
            }
        }
    }
}

/** Icon in a coloured rounded tile, used to tell sections and options apart at a glance. */
@Composable
fun IconTile(icon: ImageVector, container: Color = Halte.palette.cardMuted, tint: Color = Halte.palette.ink, size: Dp = 44.dp) {
    Box(
        Modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(container),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.52f)) }
}
