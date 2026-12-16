package com.hexl.chery.watch.presentation.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.MaterialTheme

/**
 * 手表端配色：近黑 AMOLED 底 + 克制的品牌紫点缀。
 * 大面积用中性墨色承载信息，颜色只留给关键数据与“已激活”状态。
 */
object WatchColors {
    val Bg = Color(0xFF05060B)
    val BgGlowPurple = Color(0xFF5A4BE6)
    val BgGlowBlue = Color(0xFF2B62F0)
    val Surface = Color(0xFF11141F)
    val SurfaceTop = Color(0xFF1A1E2D)
    val SurfaceBorder = Color(0xFF292F43)
    val TextPrimary = Color(0xFFF6F7FC)
    val TextSecondary = Color(0xFF9AA2B8)
    val TextTertiary = Color(0xFF6A7188)

    val Brand = Color(0xFF6D5CEA)
    val BrandDeep = Color(0xFF5748D6)
    val BrandLight = Color(0xFFA79AFF)
    val BrandSoft = Color(0xFFEDEBFF)
    val Cyan = Color(0xFF56C8FF)

    val Mint = Color(0xFF3DDC97)
    val MintSoft = Color(0xFF12362F)
    val Amber = Color(0xFFFFB547)
    val AmberDeep = Color(0xFFC57A14)
    val AmberSoft = Color(0xFF3A2A12)
    val Danger = Color(0xFFFF6B6B)
    val DangerSoft = Color(0xFF3B1A21)

    val Track = Color(0xFF1E2334)
    val DotInactive = Color(0xFF39405A)
}

@Composable
fun CherywatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}
