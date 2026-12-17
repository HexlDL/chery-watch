package com.hexl.chery.watch.ui.map

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.os.Build
import android.view.View

/**
 * 高德 2D 地图 SDK（6.0.0）不提供夜间地图样式，也没有关闭/切换地图配色的公开接口。
 * 这里通过 RenderEffect 对 MapView 施加「反色 + 180° 色相旋转 + 轻度压暗」滤镜，
 * 把浅色底图映射为与 App 深色模式一致的暗色地图；浅色模式不添加任何滤镜。
 *
 * 滤镜对地图内绘制的轨迹、标记同样生效，因此深色模式下传入 SDK 的颜色需先经
 * [amapColor] 做逆变换，滤镜作用后即可还原为设计色（白色描边、主色轨迹、起终点圆点）。
 */
private const val DARK_BRIGHTNESS = 0.92f
private const val DARK_CONTRAST = 0.92f

/** 滤镜偏移量：contrast(0.92) 带来的 0.5 * (1 - 0.92)。 */
private const val DARK_OFFSET = 0.04f

/** 合成后的 3x3 线性部分 + 偏移，等价于 CSS `invert(1) hue-rotate(180deg) brightness(.92) contrast(.92)`。 */
private val DarkLinear = arrayOf(
    floatArrayOf(0.4858f, -1.2104f, -0.1219f),
    floatArrayOf(-0.3606f, -0.3640f, -0.1219f),
    floatArrayOf(-0.3606f, -1.2104f, 0.7245f)
)

private val DarkOffset = floatArrayOf(0.8864f, 0.8864f, 0.8864f)

/** [DarkLinear] 的逆矩阵，用于把「想显示的颜色」换算成传入 SDK 的原始颜色。 */
private val DarkInverse = arrayOf(
    floatArrayOf(0.678166f, -1.689509f, -0.170132f),
    floatArrayOf(-0.503308f, -0.508034f, -0.170132f),
    floatArrayOf(-0.503308f, -1.689509f, 1.011342f)
)

/** Android ColorMatrix 为 4x5 行优先，最后一列为 0..255 的偏移量。 */
private val DarkColorMatrix by lazy {
    floatArrayOf(
        DarkLinear[0][0], DarkLinear[0][1], DarkLinear[0][2], 0f, DarkOffset[0] * 255f,
        DarkLinear[1][0], DarkLinear[1][1], DarkLinear[1][2], 0f, DarkOffset[1] * 255f,
        DarkLinear[2][0], DarkLinear[2][1], DarkLinear[2][2], 0f, DarkOffset[2] * 255f,
        0f, 0f, 0f, 1f, 0f
    )
}

/**
 * 给地图视图设置/清除深色滤镜（API 31+，本工程 minSdk 32）。
 * 切换主题时重复调用即可实时更新，不需要重建地图。
 */
internal fun applyAmapMapTheme(mapView: View, dark: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    runCatching {
        mapView.setRenderEffect(
            if (dark) {
                RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix(DarkColorMatrix)))
            } else {
                null
            }
        )
    }
}

/**
 * 深色模式下地图被滤镜整体变换，这里把最终希望呈现的 ARGB 颜色反算为滤镜前的颜色，
 * 保证轨迹、起终点/车辆标记在暗色底图上仍是设计色；浅色模式原样返回。
 */
internal fun amapColor(argb: Int, dark: Boolean): Int {
    if (!dark) return argb
    val r = ((argb shr 16) and 0xFF) / 255f - DarkOffset[0]
    val g = ((argb shr 8) and 0xFF) / 255f - DarkOffset[1]
    val b = (argb and 0xFF) / 255f - DarkOffset[2]
    val inv = DarkInverse
    val outR = (inv[0][0] * r + inv[0][1] * g + inv[0][2] * b).coerceIn(0f, 1f)
    val outG = (inv[1][0] * r + inv[1][1] * g + inv[1][2] * b).coerceIn(0f, 1f)
    val outB = (inv[2][0] * r + inv[2][1] * g + inv[2][2] * b).coerceIn(0f, 1f)
    val alpha = (argb ushr 24) and 0xFF
    return (alpha shl 24) or
        ((outR * 255f + 0.5f).toInt() shl 16) or
        ((outG * 255f + 0.5f).toInt() shl 8) or
        (outB * 255f + 0.5f).toInt()
}
