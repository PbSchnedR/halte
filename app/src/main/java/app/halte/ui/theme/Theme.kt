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
 * Palette: sage page, cream cards, deep olive ink, one terracotta accent.
 * The accent is only for things that need attention (setup missing, a rough day, removing a rule).
 */
@Immutable
data class HaltePalette(
    val page: Color,
    /** Secondary text placed directly on [page] (keeps AA contrast on sage). */
    val pageMuted: Color,
    val card: Color,
    val cardMuted: Color,
    val ink: Color,
    val inkMuted: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val onAccent: Color,
    /** Home background by how the day is going. */
    val toneGood: Color,
    val toneMid: Color,
    val toneBad: Color,
    val onToneBad: Color,
    val isDark: Boolean,
)

private val Light = HaltePalette(
    page = Color(0xFF95A267),
    pageMuted = Color(0xFF2F3720),
    card = Color(0xFFEEF0DC),
    cardMuted = Color(0xFFDFE3C4),
    ink = Color(0xFF1E2414),
    inkMuted = Color(0xFF565E43),
    primary = Color(0xFF5F6E31),
    onPrimary = Color(0xFFEEF0DC),
    accent = Color(0xFFC9562F),
    onAccent = Color(0xFFFBF3EC),
    toneGood = Color(0xFF95A267),
    toneMid = Color(0xFFE3A048),
    toneBad = Color(0xFFC9562F),
    onToneBad = Color(0xFFFBF3EC),
    isDark = false,
)

private val Dark = HaltePalette(
    page = Color(0xFF1B1F14),
    pageMuted = Color(0xFFA9AE93),
    card = Color(0xFF272D1D),
    cardMuted = Color(0xFF333A27),
    ink = Color(0xFFE6E9D2),
    inkMuted = Color(0xFFA9AE93),
    primary = Color(0xFFB7C483),
    onPrimary = Color(0xFF1B1F14),
    accent = Color(0xFFE07A55),
    onAccent = Color(0xFF1B1F14),
    toneGood = Color(0xFF1B1F14),
    toneMid = Color(0xFF3A2D17),
    toneBad = Color(0xFF3F2016),
    onToneBad = Color(0xFFE6E9D2),
    isDark = true,
)

@OptIn(ExperimentalTextApi::class)
private val Outfit = FontFamily(
    listOf(300, 400, 500, 600, 700).map { w ->
        Font(R.font.outfit, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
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
    display = TextStyle(fontFamily = Outfit, fontWeight = FontWeight(500), fontSize = 72.sp, lineHeight = 76.sp, letterSpacing = (-2).sp),
    headline = TextStyle(fontFamily = Outfit, fontWeight = FontWeight(600), fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    title = TextStyle(fontFamily = Outfit, fontWeight = FontWeight(600), fontSize = 19.sp, lineHeight = 24.sp),
    body = TextStyle(fontFamily = Outfit, fontWeight = FontWeight(400), fontSize = 16.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontFamily = Outfit, fontWeight = FontWeight(400), fontSize = 14.sp, lineHeight = 19.sp),
    label = TextStyle(fontFamily = Outfit, fontWeight = FontWeight(500), fontSize = 15.sp, lineHeight = 20.sp),
)

/**
 * Shape rule, applied everywhere: cards 28 dp, text inputs 20 dp, anything you press is a full pill or a circle.
 */
object HalteShapes {
    val card = RoundedCornerShape(28.dp)
    val input = RoundedCornerShape(20.dp)
    val pill = CircleShape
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
        outline = p.inkMuted,
        surfaceContainerHighest = p.cardMuted,
        error = p.accent,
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
