package com.hexl.chery.watch.presentation

import android.text.format.DateFormat
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.hexl.chery.watch.presentation.theme.WatchColors
import kotlinx.coroutines.delay
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 以 240×240dp 为设计基准，按实际表盘直径等比缩放；
 * 坐标全部用设计稿坐标（120,120 为圆心），小表盘（192dp）也能落在圆形可视区内。
 */
class WatchFrameScope(val unit: Float, val widthDp: Float, val heightDp: Float) {
    fun x(designX: Float) = (widthDp / 2f + (designX - 120f) * unit).dp
    fun y(designY: Float) = (heightDp / 2f + (designY - 120f) * unit).dp
    fun d(designDp: Float) = (designDp * unit).dp
    fun fs(designSp: Float) = (designSp * unit).sp
}

@Composable
fun WatchFrame(content: @Composable WatchFrameScope.() -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val minSide = minOf(maxWidth.value, maxHeight.value)
        val unit = if (minSide > 0f) (minSide / 240f).coerceIn(0.72f, 1.3f) else 1f
        val scope = remember(unit, maxWidth.value, maxHeight.value) {
            WatchFrameScope(unit, maxWidth.value, maxHeight.value)
        }
        Box(modifier = Modifier.fillMaxSize()) {
            scope.content()
        }
    }
}

/** 近黑底 + 克制的紫/蓝氛围光 + 顶部玻璃高光；不放装饰线条，把注意力留给数据与控件。 */
@Composable
fun WatchBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(WatchColors.Bg)
        // 左上品牌紫光晕
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    WatchColors.BgGlowPurple.copy(alpha = 0.26f),
                    WatchColors.BgGlowPurple.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = Offset(w * 0.16f, h * 0.04f),
                radius = w * 0.86f
            )
        )
        // 右下冷蓝补光
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(WatchColors.BgGlowBlue.copy(alpha = 0.13f), Color.Transparent),
                center = Offset(w * 0.92f, h * 0.94f),
                radius = w * 0.62f
            )
        )
        // 顶部极淡高光，让墨色底有玻璃质感
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.045f),
                0.34f to Color.Transparent
            )
        )
        // 边缘轻微压暗，圆形边界更干净
        drawRect(
            brush = Brush.radialGradient(
                0f to Color.Transparent,
                0.70f to Color.Transparent,
                1f to Color(0x99000000),
                center = Offset(w / 2f, h / 2f),
                radius = w * 0.62f
            )
        )
    }
}

@Composable
fun rememberHaptics(): (Int) -> Unit {
    val view = LocalView.current
    return remember(view) {
        { constant -> runCatching { view.performHapticFeedback(constant) } }
    }
}

/** 按压缩放反馈（不依赖 Material ripple，Wear 上反馈更跟手）。 */
@Composable
fun Pressable(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    haptic: Boolean = true,
    disabledAlpha: Float = 0.42f,
    contentDescription: String? = null,
    onClick: () -> Unit,
    content: @Composable (pressed: Boolean) -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 720f),
        label = "pressScale"
    )
    val haptics = rememberHaptics()
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else disabledAlpha
            }
            .then(semanticsModifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button
            ) {
                if (haptic) haptics(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
    ) {
        content(pressed)
    }
}

/** 表盘顶部时间（跟随系统 12/24 小时制）。 */
@Composable
fun WatchClock(scope: WatchFrameScope) {
    val context = LocalContext.current
    val is24 = remember(context) { DateFormat.is24HourFormat(context) }
    var text by remember { mutableStateOf(formatNow(is24)) }
    LaunchedEffect(is24) {
        while (true) {
            text = formatNow(is24)
            delay(1000L - System.currentTimeMillis() % 1000L + 20L)
        }
    }
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .offset(y = scope.y(8f)),
        color = WatchColors.TextPrimary.copy(alpha = 0.84f),
        fontSize = scope.fs(14f),
        fontWeight = FontWeight.Medium,
        letterSpacing = scope.fs(0.4f),
        textAlign = TextAlign.Center,
        maxLines = 1
    )
}

private fun formatNow(is24: Boolean): String {
    val pattern = if (is24) "HH:mm" else "h:mm"
    return java.text.SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
}

/** 首页电量环：进度弧带入场与变化动画，端点高光，中央大号电量与续航。 */
@Composable
fun BatteryGauge(
    scope: WatchFrameScope,
    battery: Double?,
    range: Double?,
    isBattery: Boolean,
    modifier: Modifier = Modifier
) {
    val hasBattery = battery != null
    val target = if (hasBattery) ((battery!! / 100.0).coerceIn(0.0, 1.0)).toFloat() else 0f
    val progress = remember { Animatable(0f) }
    LaunchedEffect(target) {
        progress.animateTo(target, animationSpec = tween(900, easing = FastOutSlowInEasing))
    }
    val pct = progress.value
    val low = hasBattery && target <= 0.2f
    val ringColors = if (low) {
        listOf(Color(0xFFFFA24A), WatchColors.Danger, Color(0xFFFFA24A), WatchColors.Amber)
    } else {
        listOf(
            WatchColors.Brand,
            WatchColors.BrandLight,
            Color(0xFF8FA0FF),
            WatchColors.Cyan,
            WatchColors.Brand
        )
    }
    val numberColor by animateColorAsState(
        targetValue = if (low) WatchColors.Amber else WatchColors.TextPrimary,
        animationSpec = tween(400),
        label = "batteryNumberColor"
    )
    val numberText = if (hasBattery) {
        (pct * 100f).roundToInt().coerceIn(0, 100).toString()
    } else {
        "--"
    }

    val gaugeDescription = when {
        !hasBattery -> if (isBattery) "剩余电量未知" else "剩余油量未知"
        else -> {
            val kind = if (isBattery) "剩余电量" else "剩余油量"
            val rangeText = range?.let { "，续航 ${it.roundToInt()} 公里" }.orEmpty()
            "$kind ${battery?.roundToInt() ?: 0}%$rangeText"
        }
    }

    Box(
        modifier = modifier
            .size(scope.d(116f))
            .semantics { contentDescription = gaugeDescription },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = scope.d(8f).toPx()
            val glowStroke = scope.d(15f).toPx()
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f - scope.d(9f).toPx()
            val topLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            val startAngle = 135f
            val fullSweep = 270f
            val sweep = fullSweep * pct

            drawArc(
                color = WatchColors.Track,
                startAngle = startAngle,
                sweepAngle = fullSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (sweep > 1.2f) {
                drawArc(
                    color = (if (low) WatchColors.Amber else WatchColors.BrandLight).copy(alpha = 0.17f),
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = glowStroke, cap = StrokeCap.Round)
                )
                rotate(degrees = startAngle, pivot = center) {
                    drawArc(
                        brush = Brush.sweepGradient(colors = ringColors, center = center),
                        startAngle = 0f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
                val endAngle = Math.toRadians((startAngle + sweep).toDouble())
                val knob = Offset(
                    center.x + radius * cos(endAngle).toFloat(),
                    center.y + radius * sin(endAngle).toFloat()
                )
                drawCircle(color = Color.White.copy(alpha = 0.96f), radius = scope.d(4.8f).toPx(), center = knob)
                drawCircle(
                    color = if (low) WatchColors.Danger else WatchColors.BrandLight,
                    radius = scope.d(2.2f).toPx(),
                    center = knob
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (isBattery) "剩余电量" else "剩余油量",
                color = WatchColors.TextSecondary,
                fontSize = scope.fs(9.4f),
                fontWeight = FontWeight.Medium,
                letterSpacing = scope.fs(0.5f),
                lineHeight = scope.fs(10.5f),
                maxLines = 1
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = numberText,
                    color = numberColor,
                    fontSize = scope.fs(39f),
                    fontWeight = FontWeight.Bold,
                    lineHeight = scope.fs(40f),
                    letterSpacing = scope.fs(-1f),
                    maxLines = 1
                )
                Text(
                    text = "%",
                    color = WatchColors.TextSecondary,
                    fontSize = scope.fs(14.5f),
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = scope.fs(17f),
                    modifier = Modifier.padding(bottom = scope.d(5.5f), start = scope.d(1f))
                )
            }
            Spacer(modifier = Modifier.height(scope.d(1f)))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = range?.roundToInt()?.coerceAtLeast(0)?.toString() ?: "--",
                    color = WatchColors.TextPrimary,
                    fontSize = scope.fs(19f),
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = scope.fs(21f),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(scope.d(2.5f)))
                Text(
                    text = "km",
                    color = WatchColors.TextSecondary,
                    fontSize = scope.fs(9.6f),
                    lineHeight = scope.fs(11f),
                    modifier = Modifier.padding(bottom = scope.d(2.5f))
                )
            }
        }
    }
}

enum class PillStyle { PRIMARY, GLASS, AMBER, DANGER }

/** 统一的大号胶囊按钮：空调提交、确认页、引导页、错误页复用。 */
@Composable
fun WatchPillButton(
    scope: WatchFrameScope,
    label: String,
    style: PillStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Float = 136f,
    height: Float = 42f,
    leadingIcon: WatchIcon? = null,
    busy: Boolean = false,
    busyLabel: String = "发送中",
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val shape = RoundedCornerShape(scope.d(50f))
    val brush: Brush
    val borderColor: Color
    val contentColor: Color
    val glowColor: Color
    when (style) {
        PillStyle.PRIMARY -> {
            brush = Brush.horizontalGradient(
                listOf(WatchColors.BrandDeep, WatchColors.Brand, WatchColors.BrandLight)
            )
            borderColor = WatchColors.BrandLight.copy(alpha = 0.55f)
            contentColor = Color.White
            glowColor = WatchColors.Brand
        }

        PillStyle.GLASS -> {
            brush = Brush.verticalGradient(listOf(WatchColors.SurfaceTop, WatchColors.Surface))
            borderColor = WatchColors.SurfaceBorder
            contentColor = WatchColors.TextPrimary
            glowColor = Color.Transparent
        }

        PillStyle.AMBER -> {
            brush = Brush.horizontalGradient(listOf(WatchColors.AmberDeep, Color(0xFFF0A02B), WatchColors.Amber))
            borderColor = Color(0xFFFFD48E).copy(alpha = 0.65f)
            contentColor = Color(0xFF221403)
            glowColor = WatchColors.AmberDeep
        }

        PillStyle.DANGER -> {
            brush = Brush.horizontalGradient(listOf(Color(0xFFB7474F), WatchColors.Danger))
            borderColor = Color(0xFFFFB3B3).copy(alpha = 0.55f)
            contentColor = Color.White
            glowColor = WatchColors.Danger
        }
    }
    val shadowModifier = if (style == PillStyle.PRIMARY || style == PillStyle.AMBER) {
        Modifier.shadow(
            elevation = scope.d(10f),
            shape = shape,
            ambientColor = glowColor,
            spotColor = glowColor
        )
    } else {
        Modifier
    }
    Pressable(
        modifier = modifier
            .size(width = scope.d(width), height = scope.d(height))
            .then(shadowModifier)
            .clip(shape)
            .background(brush)
            .border(scope.d(1f), borderColor, shape),
        enabled = enabled && !busy,
        pressedScale = 0.95f,
        // 发送中保持按钮高亮，只把可点击态关掉，避免整块变灰看不清进度
        disabledAlpha = if (busy) 0.94f else 0.42f,
        contentDescription = contentDescription ?: label,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(scope.d(15f)),
                    color = contentColor,
                    strokeWidth = scope.d(2f)
                )
                Spacer(modifier = Modifier.width(scope.d(6f)))
                Text(
                    text = busyLabel,
                    color = contentColor,
                    fontSize = scope.fs(13.5f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            } else {
                if (leadingIcon != null) {
                    WatchIconView(
                        icon = leadingIcon,
                        tint = contentColor,
                        modifier = Modifier.size(scope.d(15f)),
                        strokeWidth = 2.1f
                    )
                    Spacer(modifier = Modifier.width(scope.d(5f)))
                }
                Text(
                    text = label,
                    color = contentColor,
                    fontSize = scope.fs(13.5f),
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = scope.fs(0.2f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** 圆形图标按钮（空调温度 -/+）。 */
@Composable
fun CircleIconButton(
    scope: WatchFrameScope,
    icon: WatchIcon,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Float = 46f
) {
    Pressable(
        modifier = modifier
            .size(scope.d(diameter))
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(WatchColors.SurfaceTop, WatchColors.Surface)))
            .border(scope.d(1f), WatchColors.SurfaceBorder, CircleShape),
        enabled = enabled,
        pressedScale = 0.9f,
        contentDescription = contentDescription,
        onClick = onClick
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            WatchIconView(
                icon = icon,
                tint = WatchColors.TextPrimary,
                modifier = Modifier.size(scope.d(18f)),
                strokeWidth = 2.2f
            )
        }
    }
}

/** 自绘开关：品牌紫轨道 + 白色滑块，通常放在整行可点击区域内使用。 */
@Composable
fun WatchToggle(
    scope: WatchFrameScope,
    checked: Boolean,
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) WatchColors.Brand else WatchColors.Track,
        animationSpec = tween(180),
        label = "toggleTrack"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) WatchColors.BrandLight.copy(alpha = 0.75f) else WatchColors.SurfaceBorder,
        animationSpec = tween(180),
        label = "toggleBorder"
    )
    val thumbX by androidx.compose.animation.core.animateDpAsState(
        targetValue = scope.d(if (checked) 23f else 3f),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "toggleThumb"
    )
    Box(
        modifier = modifier
            .size(width = scope.d(46f), height = scope.d(26f))
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .border(scope.d(1f), borderColor, RoundedCornerShape(50))
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbX, y = scope.d(3f))
                .size(scope.d(20f))
                .shadow(scope.d(3f), CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/** 底部页面指示：当前页为紫色短条，另一页为暗色圆点。 */
@Composable
fun PageDots(scope: WatchFrameScope, count: Int, current: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .offset(y = scope.y(212f))
            .height(scope.d(14f)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            val active = index == current
            val width by androidx.compose.animation.core.animateDpAsState(
                targetValue = scope.d(if (active) 16f else 5f),
                animationSpec = tween(220),
                label = "pageDotWidth"
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = scope.d(3.5f))
                    .size(width = width, height = scope.d(5f))
                    .clip(RoundedCornerShape(50))
                    .background(if (active) WatchColors.BrandLight else WatchColors.DotInactive)
            )
        }
    }
}

/** 居中结果提示：半透明遮罩 + 不透明卡片，2.2s（成功/提示）或 4.2s（警告/错误）后自动收起，点任意处提前关闭。 */
@Composable
fun WatchBannerHost(scope: WatchFrameScope, banner: WatchBanner?, onDismiss: () -> Unit) {
    var lastBanner by remember { mutableStateOf<WatchBanner?>(null) }
    LaunchedEffect(banner) {
        if (banner != null) lastBanner = banner
    }
    AnimatedVisibility(
        visible = banner != null,
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f),
        enter = fadeIn(tween(150)) + androidx.compose.animation.scaleIn(tween(190), initialScale = 0.9f),
        exit = fadeOut(tween(150)) + androidx.compose.animation.scaleOut(tween(150), targetScale = 0.94f)
    ) {
        val shown = banner ?: lastBanner
        if (shown != null) {
            val accent = when (shown.kind) {
                BannerKind.SUCCESS -> WatchColors.Mint
                BannerKind.INFO -> WatchColors.BrandLight
                BannerKind.WARN -> WatchColors.Amber
                BannerKind.ERROR -> WatchColors.Danger
            }
            val icon = when (shown.kind) {
                BannerKind.SUCCESS -> WatchIcon.CHECK
                BannerKind.INFO -> WatchIcon.INFO
                BannerKind.WARN, BannerKind.ERROR -> WatchIcon.WARNING
            }
            val dismissInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB305060A))
                    .clickable(
                        interactionSource = dismissInteraction,
                        indication = null,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = scope.d(28f))
                        .widthIn(max = scope.d(164f))
                        .shadow(
                            elevation = scope.d(14f),
                            shape = RoundedCornerShape(scope.d(20f)),
                            ambientColor = accent,
                            spotColor = accent
                        )
                        .clip(RoundedCornerShape(scope.d(20f)))
                        .background(Color(0xFF171B2A))
                        .border(scope.d(1f), accent.copy(alpha = 0.55f), RoundedCornerShape(scope.d(20f)))
                        .padding(horizontal = scope.d(12f), vertical = scope.d(10f)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(scope.d(28f))
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        WatchIconView(
                            icon = icon,
                            tint = accent,
                            modifier = Modifier.size(scope.d(15f)),
                            strokeWidth = 2.1f
                        )
                    }
                    Spacer(modifier = Modifier.width(scope.d(9f)))
                    Text(
                        text = shown.text,
                        color = WatchColors.TextPrimary,
                        fontSize = scope.fs(11.8f),
                        lineHeight = scope.fs(15.5f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** 加载/等待同步时旋转的轨道弧。 */
@Composable
fun rememberOrbitAngle(running: Boolean = true): Float {
    val transition = rememberInfiniteTransition(label = "orbit")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitAngle"
    )
    return if (running) angle else 0f
}
