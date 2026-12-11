package com.kerenarbel.app.ui

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The app's look (art package 2026-12-11, ART_DIRECTION.md, then the owner's notes): a deep olive night theme by
 * default - the artwork (res/drawable-nodpi/art_*.webp) is made for it - and a warm ivory day theme for those who
 * read on a light page. Gold, sage and terracotta in both; never pure white.
 */
object Palette {
    // night
    val Background = Color(0xFF171E19)
    val Surface = Color(0xFF222C24)
    val Elevated = Color(0xFF2D382E)
    val Text = Color(0xFFF4EBDD)
    val TextSoft = Color(0xFFC9C4B5)
    val Gold = Color(0xFFDDB96D)
    val Sage = Color(0xFFA9B69E)
    val Terracotta = Color(0xFFC98777)
    val Divider = Color(0xFF465045)

    // day
    val Ivory = Color(0xFFF6F0E4)
    val IvoryDeep = Color(0xFFEDE5D5)
    val IvoryEdge = Color(0xFFE3D9C5)
    val Ink = Color(0xFF2B2C23)
    val InkSoft = Color(0xFF5E5D4F)
    val Olive = Color(0xFF5A6741)
    val TerracottaDeep = Color(0xFFA65F4E)
    val GoldDeep = Color(0xFF8E7028)
    val Line = Color(0xFFD5CAB4)
}

private val Night = darkColorScheme(
    primary = Palette.Gold, onPrimary = Color(0xFF2B2310),
    primaryContainer = Color(0xFF4A3F22), onPrimaryContainer = Color(0xFFF6E7C4),
    secondary = Palette.Sage, onSecondary = Color(0xFF1E271F),
    secondaryContainer = Color(0xFF3A4A3D), onSecondaryContainer = Color(0xFFE2EADB),
    tertiary = Palette.Terracotta, onTertiary = Color(0xFF2E1712),
    tertiaryContainer = Color(0xFF4E352E), onTertiaryContainer = Color(0xFFF7DCD4),
    background = Palette.Background, onBackground = Palette.Text,
    surface = Palette.Background, onSurface = Palette.Text,
    surfaceVariant = Palette.Elevated, onSurfaceVariant = Palette.TextSoft,
    surfaceContainerLowest = Color(0xFF121813), surfaceContainerLow = Color(0xFF1C241E),
    surfaceContainer = Palette.Surface, surfaceContainerHigh = Palette.Elevated, surfaceContainerHighest = Color(0xFF364236),
    outline = Color(0xFF7D877A), outlineVariant = Palette.Divider,
)

private val Day = lightColorScheme(
    primary = Palette.Olive, onPrimary = Palette.Ivory,
    primaryContainer = Color(0xFFDDE3CB), onPrimaryContainer = Color(0xFF242C14),
    secondary = Palette.TerracottaDeep, onSecondary = Palette.Ivory,
    secondaryContainer = Color(0xFFF1D9CF), onSecondaryContainer = Color(0xFF3D1C13),
    tertiary = Palette.GoldDeep, onTertiary = Palette.Ivory,
    tertiaryContainer = Color(0xFFF0E1BB), onTertiaryContainer = Color(0xFF2E2406),
    background = Palette.Ivory, onBackground = Palette.Ink,
    surface = Palette.Ivory, onSurface = Palette.Ink,
    surfaceVariant = Palette.IvoryEdge, onSurfaceVariant = Palette.InkSoft,
    surfaceContainerLowest = Color(0xFFFBF7EF), surfaceContainerLow = Color(0xFFF2EBDD),
    surfaceContainer = Palette.IvoryDeep, surfaceContainerHigh = Palette.IvoryEdge, surfaceContainerHighest = Color(0xFFDACFB9),
    outline = Color(0xFF8E8875), outlineVariant = Palette.Line,
)

/** The accent that stands for "Keren's gold": gold at night, a deep gold by day (gold on ivory does not read). */
val ColorScheme.gold get() = if (this.background == Palette.Background) Palette.Gold else Palette.GoldDeep

private val Type = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Light),
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Light, letterSpacing = 0.sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Light),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Normal, lineHeight = 36.sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Medium),
        labelLarge = t.labelLarge.copy(letterSpacing = 0.sp),
        bodyLarge = t.bodyLarge.copy(lineHeight = 26.sp),
    )
}

/** Pills for chips and buttons, soft cards (ART_DIRECTION: 16-24dp radius). */
private val Shape = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(50),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val ReadingStyle = TextStyle(fontSize = 18.sp, lineHeight = 30.sp)

/** Night (default) or day, kept on the phone. */
object ThemeChoice {
    private val _dark = MutableStateFlow(true)
    val dark: StateFlow<Boolean> = _dark

    fun load(ctx: Context) {
        _dark.value = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("dark", true)
    }

    fun set(ctx: Context, dark: Boolean) {
        _dark.value = dark
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("dark", dark).apply()
    }
}

/** Whether the night theme is on: the artwork is drawn softer by day. */
val LocalDark = staticCompositionLocalOf { true }

/** Hebrew, right to left, whatever the phone's language. */
@Composable
fun KerenTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Night else Day, typography = Type, shapes = Shape) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalDark provides dark, content = content)
    }
}
