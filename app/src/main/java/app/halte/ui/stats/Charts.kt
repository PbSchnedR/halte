package app.halte.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HaltePalette
import app.halte.ui.theme.HalteShapes

/** Openings that went through. Neutral on purpose: the chart shows, it does not scold. */
val HaltePalette.opened: Color get() = outline

/**
 * Bars over a scale of two [step]s. The avoided part, when [stacked], sits at the bottom.
 * Tap or slide to select. [description] says everything the drawing shows.
 * [axis] has one label per bar, or fewer labels that each start an equal share of the width.
 */
@Composable
fun BarChart(
    bars: List<Bar>,
    step: Double,
    tick: (Double) -> String,
    axis: List<String>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    description: String,
    stacked: Boolean,
    goal: Double? = null,
) {
    val p = Halte.palette
    val style = Halte.type.bodySmall.copy(color = p.inkMuted)
    val measurer = rememberTextMeasurer()
    val ticks = remember(measurer, step, style) { listOf(0.0, step, step * 2).map { it to measurer.measure(tick(it), style) } }
    val gutter = ticks.maxOf { it.second.size.width }.toFloat()
    val gutterDp = with(LocalDensity.current) { gutter.toDp() } + GUTTER_GAP
    val select by rememberUpdatedState(onSelect)

    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        Canvas(
            Modifier.fillMaxWidth().height(184.dp)
                .pointerInput(bars.size, gutterDp) {
                    val plot = size.width - gutterDp.toPx()
                    detectTapGestures { select(indexAt(it.x, plot, bars.size)) }
                }
                .pointerInput(bars.size, gutterDp) {
                    val plot = size.width - gutterDp.toPx()
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        select(indexAt(change.position.x, plot, bars.size))
                    }
                }
        ) {
            val half = ticks.first().second.size.height / 2f
            val plotW = size.width - gutterDp.toPx()
            val base = size.height - half
            val plotH = base - half
            val top = step * 2
            fun y(value: Double) = base - (plotH * (value / top)).toFloat()
            val slot = plotW / bars.size

            // Selection is a column behind the bar, so it does not depend on telling two hues apart.
            selected?.let {
                drawRoundRect(p.cardMuted, Offset(it * slot, half), Size(slot, plotH), CornerRadius(6.dp.toPx()))
            }
            ticks.forEach { (value, label) ->
                drawLine(p.cardMuted, Offset(0f, y(value)), Offset(plotW, y(value)), 1.dp.toPx())
                drawText(label, topLeft = Offset(size.width - label.size.width, y(value) - half))
            }

            val barW = minOf(slot * 0.66f, 24.dp.toPx())
            bars.forEachIndexed { i, bar ->
                val x = i * slot + (slot - barW) / 2
                when (bar.state) {
                    Bar.State.FUTURE -> Unit
                    Bar.State.MISSING -> {
                        val r = minOf(barW / 2, 4.dp.toPx())
                        drawCircle(p.inkMuted, r, Offset(x + barW / 2, base - r - 4.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                    }
                    Bar.State.KNOWN -> {
                        val barTop = y(bar.value)
                        when {
                            bar.value <= 0 -> drawRect(p.opened, Offset(x, base - 2.dp.toPx()), Size(barW, 2.dp.toPx()))
                            !stacked -> column(p.primary, x, barTop, barW, base, roundTop = true)
                            else -> {
                                val split = y(bar.part)
                                val both = bar.part > 0 && bar.part < bar.value
                                if (bar.part > 0) column(p.primary, x, split, barW, base, roundTop = !both)
                                if (bar.part < bar.value) {
                                    column(p.opened, x, barTop, barW, if (both) split - 2.dp.toPx() else base, roundTop = true)
                                }
                            }
                        }
                    }
                }
            }
            goal?.let {
                drawLine(p.ink, Offset(0f, y(it)), Offset(plotW, y(it)), 1.5.dp.toPx(), pathEffect = goalDash())
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().padding(end = gutterDp)) {
            axis.forEach { label ->
                Text(
                    label,
                    style = style,
                    textAlign = if (axis.size == bars.size) TextAlign.Center else TextAlign.Start,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private val GUTTER_GAP = 8.dp

private fun indexAt(x: Float, width: Float, count: Int): Int =
    if (width <= 0f) 0 else (x / width * count).toInt().coerceIn(0, count - 1)

private fun DrawScope.goalDash() = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))

private fun DrawScope.column(color: Color, x: Float, top: Float, width: Float, bottom: Float, roundTop: Boolean) {
    if (bottom <= top) return
    val r = if (roundTop) CornerRadius(minOf(4.dp.toPx(), width / 2, bottom - top)) else CornerRadius.Zero
    val path = Path().apply {
        addRoundRect(RoundRect(Rect(x, top, x + width, bottom), topLeft = r, topRight = r))
    }
    drawPath(path, color)
}

@Composable
fun LegendSwatch(color: Color, text: String) = LegendRow(text) {
    Box(Modifier.size(12.dp).clip(HalteShapes.pill).background(color))
}

@Composable
fun LegendMissing() = LegendRow("pas de données") {
    Box(Modifier.size(12.dp).border(1.5.dp, Halte.palette.inkMuted, HalteShapes.pill))
}

@Composable
fun LegendGoal(text: String) = LegendRow(text) {
    val ink = Halte.palette.ink
    Canvas(Modifier.size(20.dp, 12.dp)) {
        drawLine(ink, Offset(0f, center.y), Offset(size.width, center.y), 1.5.dp.toPx(), pathEffect = goalDash())
    }
}

@Composable
private fun LegendRow(text: String, mark: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        mark()
        Spacer(Modifier.width(6.dp))
        Text(text, style = Halte.type.bodySmall, color = Halte.palette.inkMuted)
    }
}

/** Fill and content colour for intensity 0..4, each pair checked at 4.5:1 or better. */
private fun HaltePalette.level(level: Int): Pair<Color, Color> = when (level) {
    0 -> cardMuted to ink
    1 -> lerp(cardMuted, primary, 0.15f) to ink
    2 -> lerp(cardMuted, primary, 0.30f) to ink
    3 -> if (isDark) lerp(cardMuted, primary, 0.70f) to onPrimary else lerp(cardMuted, primary, 0.50f) to ink
    else -> primary to onPrimary
}

/**
 * A month from Monday to Sunday. Intensity is told twice: by the fill and by one to four dots.
 * [blanks] is the number of empty places before the 1st.
 */
@Composable
fun MonthCalendar(
    days: List<Bar>,
    blanks: Int,
    step: Double,
    selected: Int?,
    onSelect: (Int) -> Unit,
    describe: (Int) -> String,
) {
    val p = Halte.palette
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            WEEK_LETTERS.forEach {
                Text(it, style = Halte.type.bodySmall, color = p.inkMuted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        val weeks = (blanks + days.size + 6) / 7
        repeat(weeks) { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(7) { column ->
                    val i = week * 7 + column - blanks
                    val day = days.getOrNull(i)
                    if (day == null) Spacer(Modifier.weight(1f))
                    else DayCell(i + 1, day, step, i == selected, { onSelect(i) }, describe(i), Modifier.weight(1f))
                }
            }
        }
    }
}

val WEEK_LETTERS = listOf("L", "M", "M", "J", "V", "S", "D")

@Composable
private fun DayCell(
    number: Int,
    day: Bar,
    step: Double,
    selected: Boolean,
    onClick: () -> Unit,
    description: String,
    modifier: Modifier,
) {
    val p = Halte.palette
    val known = day.state == Bar.State.KNOWN
    val level = if (known) intensity(day.value, step) else 0
    val (fill, content) = if (known) p.level(level) else Color.Transparent to p.inkMuted
    val outline = when {
        selected -> Modifier.border(2.5.dp, p.ink, HalteShapes.tile)
        day.state == Bar.State.MISSING -> Modifier.border(1.dp, p.outline, HalteShapes.tile)
        else -> Modifier
    }
    Box(
        modifier.heightIn(min = 48.dp).clip(HalteShapes.tile).background(fill).then(outline)
            .selectable(selected = selected, enabled = day.state != Bar.State.FUTURE, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$number", style = Halte.type.bodySmall, color = content, maxLines = 1, softWrap = false)
            LevelDots(level, content)
        }
    }
}

/** Takes its height even when empty, so that day numbers stay aligned. */
@Composable
private fun LevelDots(level: Int, color: Color) {
    Canvas(Modifier.size(22.dp, 6.dp)) {
        val r = 2.dp.toPx()
        val gap = 6.dp.toPx()
        val start = center.x - gap * (level - 1) / 2
        repeat(level) { drawCircle(color, r, Offset(start + it * gap, center.y)) }
    }
}

/** Explains one intensity level of [MonthCalendar]. */
@Composable
fun LegendLevel(level: Int, text: String) {
    val (fill, content) = Halte.palette.level(level)
    LegendRow(text) {
        Box(Modifier.size(32.dp, 18.dp).clip(HalteShapes.pill).background(fill), contentAlignment = Alignment.Center) {
            LevelDots(level, content)
        }
    }
}
