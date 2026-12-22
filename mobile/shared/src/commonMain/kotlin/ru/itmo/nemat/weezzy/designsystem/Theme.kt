package ru.itmo.nemat.weezzy.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.Font
import weezzy_mobile.shared.generated.resources.Res
import weezzy_mobile.shared.generated.resources.inter_regular
import weezzy_mobile.shared.generated.resources.inter_semibold

@Immutable
data class WeezzySpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val xxl: Dp = 48.dp,
)

private val LocalSpacing = staticCompositionLocalOf { WeezzySpacing() }

@Immutable
data class WeezzyPhotoColors(
    val content: Color = Color(0xFFFFFFFF),
    val contentMuted: Color = Color(0xE0FFFFFF),
    val inactive: Color = Color(0x66FFFFFF),
    val scrimLight: Color = Color(0x33000000),
    val scrimMedium: Color = Color(0x6E000000),
    val scrimStrong: Color = Color(0xCC000000),
    val textShadow: Shadow = Shadow(Color(0x44000000), Offset(0f, 2f), 10f),
)

private val LocalPhotoColors = staticCompositionLocalOf { WeezzyPhotoColors() }

object WeezzyTheme {
    val spacing: WeezzySpacing
        @Composable @ReadOnlyComposable get() = LocalSpacing.current
    val colors: ColorScheme
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme
    val typography: Typography
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography
    val shapes: Shapes
        @Composable @ReadOnlyComposable get() = MaterialTheme.shapes
    val photo: WeezzyPhotoColors
        @Composable @ReadOnlyComposable get() = LocalPhotoColors.current
}

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF111114),
    primaryContainer = Color(0xFF1C2A45),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFC1C1C7),
    onSecondary = Color(0xFF111114),
    secondaryContainer = Color(0xFF2E2E34),
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiary = Color(0xFF9EBDFF),
    onTertiary = Color(0xFF0C1A38),
    background = Color(0xFF0C0C0F),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF0C0C0F),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF232327),
    onSurfaceVariant = Color(0xFFAAAAB2),
    surfaceContainerLowest = Color(0xFF050507),
    surfaceContainerLow = Color(0xFF141418),
    surfaceContainer = Color(0xFF19191D),
    surfaceContainerHigh = Color(0xFF232327),
    surfaceContainerHighest = Color(0xFF47474F),
    inverseSurface = Color(0xFFFFFFFF),
    inverseOnSurface = Color(0xFF111114),
    outline = Color(0xFF5C5C64),
    outlineVariant = Color(0xFF2C2C31),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0A08),
    errorContainer = Color(0xFF3A1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF111114),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF0C1A38),
    secondary = Color(0xFF4A4A52),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E6EA),
    onSecondaryContainer = Color(0xFF111114),
    tertiary = Color(0xFF2F62D9),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0C0C0F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0C0C0F),
    surfaceVariant = Color(0xFFEDEDF0),
    onSurfaceVariant = Color(0xFF6B6B73),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7F9),
    surfaceContainer = Color(0xFFF3F3F5),
    surfaceContainerHigh = Color(0xFFEDEDF0),
    surfaceContainerHighest = Color(0xFFD9D9DF),
    inverseSurface = Color(0xFF111114),
    inverseOnSurface = Color(0xFFFFFFFF),
    outline = Color(0xFFA5A5AD),
    outlineVariant = Color(0xFFE1E1E6),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    scrim = Color(0xFF000000),
)

private val WeezzyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
private fun weezzyTypography(): Typography {
    val inter = FontFamily(
        Font(Res.font.inter_regular, FontWeight.Normal),
        Font(Res.font.inter_semibold, FontWeight.SemiBold),
    )
    return remember(inter) {
        fun style(size: Int, lineHeight: Int, weight: FontWeight, tracking: Double) = TextStyle(
            fontFamily = inter,
            fontWeight = weight,
            fontSize = size.sp,
            lineHeight = lineHeight.sp,
            letterSpacing = tracking.em,
        )
        Typography(
            displayLarge = style(48, 52, FontWeight.SemiBold, -0.045),
            displayMedium = style(40, 44, FontWeight.SemiBold, -0.045),
            displaySmall = style(34, 38, FontWeight.SemiBold, -0.045),
            headlineLarge = style(36, 40, FontWeight.SemiBold, -0.04),
            headlineMedium = style(32, 36, FontWeight.SemiBold, -0.04),
            headlineSmall = style(25, 30, FontWeight.SemiBold, -0.04),
            titleLarge = style(21, 26, FontWeight.SemiBold, -0.03),
            titleMedium = style(19, 24, FontWeight.SemiBold, -0.03),
            titleSmall = style(17, 22, FontWeight.SemiBold, -0.025),
            bodyLarge = style(16, 22, FontWeight.Normal, -0.025),
            bodyMedium = style(15, 20, FontWeight.Normal, -0.02),
            bodySmall = style(13, 18, FontWeight.Normal, -0.01),
            labelLarge = style(16, 20, FontWeight.SemiBold, -0.025),
            labelMedium = style(13, 16, FontWeight.SemiBold, -0.01),
            labelSmall = style(11, 14, FontWeight.Normal, -0.01),
        )
    }
}

@Composable
fun WeezzyTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalSpacing provides WeezzySpacing()) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = weezzyTypography(),
            shapes = WeezzyShapes,
            content = content,
        )
    }
}
