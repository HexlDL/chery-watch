package com.hexl.chery.watch.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 全应用的 Material 配色统一为「柔和淡紫 + 白色圆角卡片」的靛蓝风格，
 * 与登录页、行程页、我的页共用同一套色值；不再跟随系统壁纸动态取色。
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF5B5BD6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9E8FB),
    onPrimaryContainer = Color(0xFF3D3DA8),
    inversePrimary = Color(0xFF9C9CF4),
    secondary = Color(0xFF7C6CF0),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9E8FB),
    onSecondaryContainer = Color(0xFF4A4AC8),
    tertiary = Color(0xFF7C6CF0),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFECEC),
    onTertiaryContainer = Color(0xFFC62828),
    background = Color(0xFFF4F5FB),
    onBackground = Color(0xFF1B1B2A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1B2A),
    surfaceVariant = Color(0xFFE9E8FB),
    onSurfaceVariant = Color(0xFF8C8CA3),
    surfaceTint = Color(0xFF5B5BD6),
    inverseSurface = Color(0xFF23253A),
    inverseOnSurface = Color(0xFFF2F3FA),
    error = Color(0xFFD14343),
    onError = Color.White,
    errorContainer = Color(0xFFFFECEC),
    onErrorContainer = Color(0xFF8F2424),
    outline = Color(0xFFC7C7DA),
    outlineVariant = Color(0xFFE4E3F3),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE4E5F0),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFF),
    surfaceContainerHigh = Color(0xFFEFEFF8),
    surfaceContainerHighest = Color(0xFFE4E4F2)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9C9CF4),
    onPrimary = Color(0xFF16173A),
    primaryContainer = Color(0xFF2A2C4A),
    onPrimaryContainer = Color(0xFFD5D5FF),
    inversePrimary = Color(0xFF5B5BD6),
    secondary = Color(0xFFB9B4FF),
    onSecondary = Color(0xFF1B1B3A),
    secondaryContainer = Color(0xFF2A2C4A),
    onSecondaryContainer = Color(0xFFD5D5FF),
    tertiary = Color(0xFFB9B4FF),
    onTertiary = Color(0xFF1B1B3A),
    tertiaryContainer = Color(0xFF3A2328),
    onTertiaryContainer = Color(0xFFFFB4B4),
    background = Color(0xFF0F1118),
    onBackground = Color(0xFFF2F3FA),
    surface = Color(0xFF1A1D28),
    onSurface = Color(0xFFF2F3FA),
    surfaceVariant = Color(0xFF262A3A),
    onSurfaceVariant = Color(0xFF9A9CB5),
    surfaceTint = Color(0xFF9C9CF4),
    inverseSurface = Color(0xFFE9E9F2),
    inverseOnSurface = Color(0xFF1B1D29),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF3A1212),
    errorContainer = Color(0xFF3A2328),
    onErrorContainer = Color(0xFFFFB4B4),
    outline = Color(0xFF4A4E63),
    outlineVariant = Color(0xFF2C2F40),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF232634),
    surfaceDim = Color(0xFF0F1118),
    surfaceContainer = Color(0xFF1A1D28),
    surfaceContainerLow = Color(0xFF202433),
    surfaceContainerHigh = Color(0xFF2A2E40),
    surfaceContainerHighest = Color(0xFF343950)
)

@Composable
fun CherywatchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
