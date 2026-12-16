package com.hexl.chery.watch.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * 行程页与「我的」页共用的品牌配色。
 *
 * 两张页面使用固定的靛蓝视觉风格，不跟随 Material 动态取色；
 * 因此需要按深浅模式各维护一套颜色，避免深色模式下出现白底黑字刺眼的问题。
 */
@Immutable
data class AppPalette(
    val pageBg: Color,
    val cardBg: Color,
    /** 主色实底（选中胶囊、按钮等需要白字压在上面的场景）。 */
    val accent: Color,
    /** 主色文字/图标（铺在页面或卡片上的场景，深色模式需提高亮度保证对比度）。 */
    val accentText: Color,
    val accentSoft: Color,
    val title: Color,
    val sub: Color,
    val line: Color,
    val thumbBg: Color,
    val startDot: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
    val errorBg: Color,
    val errorFg: Color,
    val tagBg: Color,
    val dangerBorder: Color,
    val dangerText: Color,
    /** 正向状态（已锁车 / 已关窗 / 指令成功）。 */
    val success: Color,
    /** 警示状态（已解锁 / 已开窗 / 指令失败）。 */
    val danger: Color
)

private val LightPalette = AppPalette(
    pageBg = Color(0xFFF4F5FB),
    cardBg = Color(0xFFFFFFFF),
    accent = Color(0xFF5B5BD6),
    accentText = Color(0xFF5B5BD6),
    accentSoft = Color(0xFFE9E8FB),
    title = Color(0xFF1B1B2A),
    sub = Color(0xFF8C8CA3),
    line = Color(0xFFE4E3F3),
    thumbBg = Color(0xFFF4F4FC),
    startDot = Color(0xFF2FBF71),
    gradientStart = Color(0xFF5B5BD6),
    gradientEnd = Color(0xFF7C6CF0),
    errorBg = Color(0xFFFFF0F0),
    errorFg = Color(0xFFD14343),
    tagBg = Color(0xFFF1F1F8),
    dangerBorder = Color(0xFFE7B9B9),
    dangerText = Color(0xFFD14343),
    success = Color(0xFF2E7D32),
    danger = Color(0xFFC62828)
)

private val DarkPalette = AppPalette(
    pageBg = Color(0xFF0F1118),
    cardBg = Color(0xFF1A1D28),
    accent = Color(0xFF5B5BD6),
    accentText = Color(0xFF9C9CF4),
    accentSoft = Color(0xFF2A2C4A),
    title = Color(0xFFF2F3FA),
    sub = Color(0xFF9A9CB5),
    line = Color(0xFF2C2F40),
    thumbBg = Color(0xFF232737),
    startDot = Color(0xFF3DD68C),
    gradientStart = Color(0xFF4F4FC4),
    gradientEnd = Color(0xFF6E5FE8),
    errorBg = Color(0xFF3A2328),
    errorFg = Color(0xFFFF8F8F),
    tagBg = Color(0xFF262A3A),
    dangerBorder = Color(0xFF5C3A3F),
    dangerText = Color(0xFFFF8F8F),
    success = Color(0xFF66BB6A),
    danger = Color(0xFFFF8A8A)
)

object AppTheme {
    /** 当前深浅模式对应的配色；放在 @Composable 上下文中读取。 */
    val palette: AppPalette
        @Composable
        @ReadOnlyComposable
        get() = if (isSystemInDarkTheme()) DarkPalette else LightPalette
}
