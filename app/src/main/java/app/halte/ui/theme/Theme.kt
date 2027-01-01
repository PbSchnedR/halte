package app.halte.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.halte.R

/**
 * "Halte en chemin": a travel-poster landscape (see ui/components/Landscape.kt) above plain, high-contrast cards.
 * [accent] (coral) and [sun] are fills only: they are too light for text or thin icons in the light theme.
 * For text that warns, use [danger].
 */
@Immutable
data class HaltePalette(
    val page: Color,
    /** Secondary text placed directly on [page]. */
    val pageMuted: Color,
    val card: Color,
    /** Tinted fill inside a card: fields, tracks, unselected options. */
    val cardMuted: Color,
    val ink: Color,
    val inkMuted: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val onAccent: Color,
    val sun: Color,
    val onSun: Color,
    /** A success: goal met, app not opened. */
    val good: Color,
    val onGood: Color,
    /** Warning or destructive text and icons. */
    val danger: Color,
    val outline: Color,
    val isDark: Boolean,
)

private val Light = HaltePalette(
    page = Color(0xFFEAF3F6),
    pageMuted = Color(0xFF48636F),
    card = Color(0xFFFCFEFF),
    cardMuted = Color(0xFFDCEAEF),
    ink = Color(0xFF10303F),
    inkMuted = Color(0xFF48636F),
    primary = Color(0xFF0B5C73),
    onPrimary = Color(0xFFFCFEFF),
    accent = Color(0xFFF2603C),
    onAccent = Color(0xFF10202A),
    sun = Color(0xFFFFC23D),
    onSun = Color(0xFF10303F),
    good = Color(0xFFBFE8D0),
    onGood = Color(0xFF0E3B28),
    danger = Color(0xFFB3261E),
    outline = Color(0xFF6F8791),
    isDark = false,
)

private val Dark = HaltePalette(
    page = Color(0xFF0C1F29),
    pageMuted = Color(0xFFA9C2CC),
    card = Color(0xFF163240),
    cardMuted = Color(0xFF21424F),
    ink = Color(0xFFE9F4F7),
    inkMuted = Color(0xFFA9C2CC),
    primary = Color(0xFF7FD0E3),
    onPrimary = Color(0xFF06303D),
    accent = Color(0xFFFF8A68),
    onAccent = Color(0xFF2B0F07),
    sun = Color(0xFFFFD166),
    onSun = Color(0xFF10303F),
    good = Color(0xFF1B4D39),
    onGood = Color(0xFFC9F2DB),
    danger = Color(0xFFFFB4AB),
    outline = Color(0xFF78929D),
    isDark = true,
)

@OptIn(ExperimentalTextApi::class)
private val Outfit = FontFamily(
    listOf(300, 400, 500, 600, 700).map { w ->
        Font(R.font.outfit, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

/** Titles and big numbers only. */
@OptIn(ExperimentalTextApi::class)
private val Bricolage = FontFamily(
    listOf(700, 800).map { w ->
        Font(R.font.bricolage, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

@Immutable
data class HalteType(
    val display: TextStyle,
    val headline: TextStyle,
    val title: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
)

private val Type = HalteType(
    display = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight(800), fontSize = 64.sp, lineHeight = 68.sp, letterSpacing = (-1).sp),
    headline = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight(800), fontSize = 28.sp, lineHeight = 33.sp, letterSpacing = (-0.5).sp),
    title = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight(700), fontSize = 19.sp, lineHeight = 24.sp),
    body = TextStyle(fontFamily = Outfit, fontWeight = FontWeight(400), fontSize = 16.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontFamily = Outfit, fontWeight = FontWeight(400), fontSize = 14.sp, lineHeight = 19.sp),
    label = TextStyle(fontFamily = Outfit, fontWeight = FontWeight(500), fontSize = 15.sp, lineHeight = 20.sp),
)

/**
 * Shape rule, applied everywhere: cards 28 dp, tiles and text inputs 20 dp, anything you press is a full pill or a circle.
 */
object HalteShapes {
    val card = RoundedCornerShape(28.dp)
    val input = RoundedCornerShape(20.dp)
    val pill = CircleShape
    /** A tile inside a card, or an option to choose. */
    val tile = RoundedCornerShape(20.dp)
    /** Only on the pause screen: a doorway you stop in front of. */
    val arch = RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomStartPercent = 12, bottomEndPercent = 12)
}

private val LocalPalette = staticCompositionLocalOf { Light }
private val LocalType = staticCompositionLocalOf { Type }

object Halte {
    val palette: HaltePalette @Composable get() = LocalPalette.current
    val type: HalteType @Composable get() = LocalType.current
}

@Composable
fun HalteTheme(content: @Composable () -> Unit) {
    val p = if (isSystemInDarkTheme()) Dark else Light
    // Material components (text fields, switches) read these.
    val scheme = (if (p.isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.primary,
        onPrimary = p.onPrimary,
        background = p.page,
        surface = p.card,
        onSurface = p.ink,
        onSurfaceVariant = p.inkMuted,
        outline = p.outline,
        surfaceContainerHighest = p.cardMuted,
        error = p.danger,
    )
    val typography = Typography().let { t ->
        Typography(
            bodyLarge = Type.body, bodyMedium = Type.bodySmall, bodySmall = Type.bodySmall,
            labelLarge = Type.label, labelMedium = Type.label, titleMedium = Type.title,
            headlineSmall = Type.headline, displayLarge = Type.display,
            titleLarge = t.titleLarge.copy(fontFamily = Outfit), labelSmall = t.labelSmall.copy(fontFamily = Outfit),
        )
    }
    CompositionLocalProvider(LocalPalette provides p, LocalType provides Type) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
