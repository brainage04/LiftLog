package com.brainage04.liftlog.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Layout tokens. Every gutter, gap and row height in the app comes from here, so columns share edges. */
object Space {
    val gutter = 16.dp
    val gap = 12.dp
    val tight = 8.dp
    val hairline = 4.dp
    val section = 24.dp
    val control = 48.dp
    val field = 56.dp
    val primaryAction = 72.dp
    val statusStrip = 64.dp
    val contentMaxWidth = 720.dp
}

/** Motion tokens: fades and presses under 200 ms, ease-out on entry. */
object Motion {
    const val FADE_MS = 160
    const val PRESS_MS = 120
    const val PRESSED_SCALE = 0.97f
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
}

/** Gym lighting: near-black surfaces, one green accent, amber for rest. Contrast of body text on surfaces is above 7:1. */
private val GymColors = darkColorScheme(
    primary = Color(0xFF6EE7A0),
    onPrimary = Color(0xFF03170C),
    primaryContainer = Color(0xFF123D25),
    onPrimaryContainer = Color(0xFFC8F7DC),
    secondary = Color(0xFFFFB84D),
    onSecondary = Color(0xFF2B1800),
    secondaryContainer = Color(0xFF4A3000),
    onSecondaryContainer = Color(0xFFFFE2B5),
    tertiary = Color(0xFF7FB5FF),
    onTertiary = Color(0xFF00203F),
    tertiaryContainer = Color(0xFF1A3A5C),
    onTertiaryContainer = Color(0xFFCFE4FF),
    error = Color(0xFFFF8A80),
    background = Color(0xFF0B0D10),
    onBackground = Color(0xFFEDEFF2),
    surface = Color(0xFF101318),
    onSurface = Color(0xFFEDEFF2),
    surfaceVariant = Color(0xFF232A32),
    onSurfaceVariant = Color(0xFFB4BCC6),
    surfaceContainerLowest = Color(0xFF080A0C),
    surfaceContainerLow = Color(0xFF14181D),
    surfaceContainer = Color(0xFF181D23),
    surfaceContainerHigh = Color(0xFF20262D),
    surfaceContainerHighest = Color(0xFF2A323B),
    outline = Color(0xFF6B7682),
    outlineVariant = Color(0xFF2D353E),
)

private val DaylightColors = lightColorScheme(
    primary = Color(0xFF0F6B3C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBDF2D0),
    onPrimaryContainer = Color(0xFF002111),
    secondary = Color(0xFF8A5100),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDDB6),
    onSecondaryContainer = Color(0xFF2C1700),
    tertiary = Color(0xFF2F5FA0),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD3E4FF),
    onTertiaryContainer = Color(0xFF001B3C),
    error = Color(0xFFBA1A1A),
    background = Color(0xFFF6F8FA),
    onBackground = Color(0xFF14181D),
    surface = Color(0xFFFBFCFD),
    onSurface = Color(0xFF14181D),
    surfaceVariant = Color(0xFFE3E8EE),
    onSurfaceVariant = Color(0xFF454E58),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4F7),
    surfaceContainer = Color(0xFFEBEFF3),
    surfaceContainerHigh = Color(0xFFE5E9EE),
    surfaceContainerHighest = Color(0xFFDFE4EA),
    outline = Color(0xFF77818C),
    outlineVariant = Color(0xFFC6CDD5),
)

private val Base = Typography()

private val AppTypography = Typography(
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = Base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = Base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = Base.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
)

/** Weights, reps and times line up in columns. */
val NumericStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun LiftTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) GymColors else DaylightColors, typography = AppTypography, content = content)
}
