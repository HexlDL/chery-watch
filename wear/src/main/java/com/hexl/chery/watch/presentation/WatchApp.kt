package com.hexl.chery.watch.presentation

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hexl.chery.watch.BuildConfig
import com.hexl.chery.watch.data.WatchAction
import com.hexl.chery.watch.data.WatchOverview
import com.hexl.chery.watch.data.WatchText
import com.hexl.chery.watch.presentation.theme.WatchColors
import kotlinx.coroutines.flow.drop

@Composable
fun WatchApp(viewModel: WatchViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onForeground()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.banner?.id) {
        val banner = state.banner ?: return@LaunchedEffect
        haptics(
            when (banner.kind) {
                BannerKind.SUCCESS -> HapticFeedbackConstants.CONFIRM
                BannerKind.WARN, BannerKind.ERROR -> HapticFeedbackConstants.REJECT
                BannerKind.INFO -> HapticFeedbackConstants.CLOCK_TICK
            }
        )
    }

    BackHandler(enabled = state.sheet != WatchSheet.None) {
        viewModel.cancelSheet()
    }

    Box(modifier = Modifier.fillMaxSize().background(WatchColors.Bg)) {
        WatchBackground()
        WatchFrame {
            val frame = this
            WatchClock(frame)
            when (state.stage) {
                WatchStage.BOOT, WatchStage.LOADING -> LoadingScreen(frame)

                WatchStage.ONBOARDING -> OnboardingScreen(
                    scope = frame,
                    state = state,
                    onRetrySync = viewModel::retrySync,
                    onEnableDemo = { viewModel.setDemoMode(true) }
                )

                WatchStage.EMPTY -> MessageScreen(
                    scope = frame,
                    icon = WatchIcon.CAR,
                    accent = WatchColors.BrandLight,
                    title = "账号下暂无车辆",
                    message = state.syncHint ?: "请在手机 App 绑定车辆后重试",
                    messageColor = if (state.syncHint != null) WatchColors.Amber else WatchColors.TextSecondary,
                    buttonLabel = "刷新车况",
                    buttonIcon = WatchIcon.REFRESH,
                    buttonStyle = PillStyle.PRIMARY,
                    busy = state.refreshing,
                    busyLabel = "刷新中",
                    onAction = viewModel::retryLoad
                )

                WatchStage.ERROR -> {
                    val auth = state.authExpired
                    MessageScreen(
                        scope = frame,
                        icon = if (auth) WatchIcon.WARNING else WatchIcon.WARNING,
                        accent = if (auth) WatchColors.Amber else WatchColors.Danger,
                        title = if (auth) "登录已失效" else "车况加载失败",
                        message = state.syncHint
                            ?: state.errorMessage
                            ?: "请稍后重试",
                        messageColor = if (state.syncHint != null) WatchColors.Amber else WatchColors.TextSecondary,
                        buttonLabel = if (auth) "重新同步" else "重试",
                        buttonIcon = WatchIcon.REFRESH,
                        buttonStyle = PillStyle.PRIMARY,
                        busy = if (auth) state.syncBusy else state.refreshing,
                        busyLabel = if (auth) "同步中" else "加载中",
                        onAction = { if (auth) viewModel.retrySync() else viewModel.retryLoad() }
                    )
                }

                WatchStage.READY -> {
                    // debug 构建多一页“演示模式”，可随时开关模拟数据；正式版只有两页车控。
                    val pageCount = if (BuildConfig.DEBUG) 3 else 2
                    val pagerState = rememberPagerState(pageCount = { pageCount })
                    AnimatedContent(
                        targetState = state.sheet,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            (fadeIn(tween(180)) +
                                scaleIn(tween(240), initialScale = 0.92f) +
                                slideInVertically(tween(240)) { it / 14 }) togetherWith
                                (fadeOut(tween(150)) + scaleOut(tween(180), targetScale = 0.96f))
                        },
                        label = "watchSheet"
                    ) { sheet ->
                        when (sheet) {
                            WatchSheet.None -> MainPager(
                                scope = frame,
                                state = state,
                                pagerState = pagerState,
                                pageCount = pageCount,
                                viewModel = viewModel
                            )

                            WatchSheet.Air -> AirScreen(scope = frame, state = state, viewModel = viewModel)

                            is WatchSheet.Confirm -> ConfirmScreen(
                                scope = frame,
                                state = state,
                                action = sheet.action,
                                viewModel = viewModel
                            )
                        }
                    }
                    WatchBannerHost(scope = frame, banner = state.banner, onDismiss = viewModel::dismissBanner)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 主页面（左右滑动两页）
// ---------------------------------------------------------------------------

@Composable
private fun MainPager(
    scope: WatchFrameScope,
    state: WatchUiState,
    pagerState: PagerState,
    pageCount: Int,
    viewModel: WatchViewModel
) {
    val haptics = rememberHaptics()
    // 翻页落定给一次轻触反馈，和系统表盘/列表的滚动手感一致。
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .drop(1)
            .collect { haptics(HapticFeedbackConstants.CLOCK_TICK) }
    }
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = !state.busy
    ) { page ->
        when (page) {
            0 -> StatusPage(scope = scope, state = state, pageCount = pageCount, viewModel = viewModel)
            1 -> ControlsPage(scope = scope, state = state, pageCount = pageCount, viewModel = viewModel)
            else -> DemoPage(scope = scope, state = state, onToggleDemo = viewModel::setDemoMode)
        }
    }
}

@Composable
private fun StatusPage(
    scope: WatchFrameScope,
    state: WatchUiState,
    pageCount: Int,
    viewModel: WatchViewModel
) {
    val overview = state.overview
    Box(modifier = Modifier.fillMaxSize()) {
        StatusHeader(scope = scope, state = state, onRefresh = { viewModel.refresh(manual = true) })

        BatteryGauge(
            scope = scope,
            battery = overview?.batteryPercent,
            range = overview?.rangeKm,
            isBattery = overview?.isBattery ?: true,
            modifier = Modifier.offset(x = scope.x(62f), y = scope.y(49f))
        )

        val airOn = overview?.airOn == true
        val tailgateOpen = overview?.tailgateClosed == false
        val actionsEnabled = overview != null && !state.busy

        MainControlButton(
            scope = scope,
            modifier = Modifier
                .offset(x = scope.x(42f), y = scope.y(164f))
                .size(width = scope.d(74f), height = scope.d(45f)),
            icon = WatchIcon.AC,
            title = "空调",
            subtitle = WatchText.airButtonState(overview?.airOn, overview?.airTempInt),
            active = airOn,
            amberWhenActive = false,
            enabled = actionsEnabled,
            onClick = viewModel::openAir
        )

        MainControlButton(
            scope = scope,
            modifier = Modifier
                .offset(x = scope.x(124f), y = scope.y(164f))
                .size(width = scope.d(74f), height = scope.d(45f)),
            icon = WatchIcon.TAILGATE,
            title = "尾门",
            subtitle = WatchText.tailgateButtonState(overview?.tailgateClosed),
            active = tailgateOpen,
            amberWhenActive = true,
            enabled = actionsEnabled,
            onClick = {
                viewModel.requestAction(WatchText.tailgateAction(overview?.tailgateClosed))
            }
        )

        PageDots(scope = scope, count = pageCount, current = 0)
    }
}

/** 顶部车辆胶囊：状态点 + 车名 + 状态标签（演示/上次车况/离线），整块可点刷新。 */
@Composable
private fun StatusHeader(
    scope: WatchFrameScope,
    state: WatchUiState,
    onRefresh: () -> Unit
) {
    val overview = state.overview
    val online = overview?.online
    val dotColor = when {
        state.demoMode -> WatchColors.BrandLight
        state.stale -> WatchColors.Amber
        online == true -> WatchColors.Mint
        online == false -> WatchColors.TextTertiary
        else -> WatchColors.BrandLight
    }
    val tag = when {
        state.demoMode -> "演示数据"
        state.stale && !state.refreshing -> "上次车况"
        online == false -> "离线"
        else -> null
    }
    val tagColor = when {
        state.demoMode -> WatchColors.BrandLight
        state.stale -> WatchColors.Amber
        else -> WatchColors.TextTertiary
    }
    val spin = rememberOrbitAngle(running = state.refreshing)
    val chipShape = RoundedCornerShape(50)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .offset(y = scope.y(28f))
            .height(scope.d(25f)),
        contentAlignment = Alignment.Center
    ) {
        Pressable(
            modifier = Modifier
                .clip(chipShape)
                .background(WatchColors.Surface.copy(alpha = 0.58f))
                .border(scope.d(1f), WatchColors.SurfaceBorder.copy(alpha = 0.9f), chipShape)
                .padding(horizontal = scope.d(9f), vertical = scope.d(4f)),
            pressedScale = 0.96f,
            contentDescription = if (state.refreshing) "正在刷新车况" else "刷新车况",
            onClick = { if (!state.refreshing && !state.busy) onRefresh() }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(scope.d(6f))
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(scope.d(5f)))
                Text(
                    text = state.vehicle?.displayName ?: "我的爱车",
                    color = WatchColors.TextPrimary,
                    fontSize = scope.fs(12.5f),
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = scope.fs(15f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = scope.d(86f))
                )
                if (tag != null) {
                    Spacer(modifier = Modifier.width(scope.d(4f)))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(tagColor.copy(alpha = 0.16f))
                            .padding(horizontal = scope.d(4.5f), vertical = scope.d(1.5f))
                    ) {
                        Text(
                            text = tag,
                            color = tagColor,
                            fontSize = scope.fs(8.6f),
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = scope.fs(10f),
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = Modifier.width(scope.d(5f)))
                WatchIconView(
                    icon = WatchIcon.REFRESH,
                    tint = if (state.refreshing) WatchColors.BrandLight else WatchColors.TextSecondary.copy(alpha = 0.75f),
                    modifier = Modifier
                        .size(scope.d(11f))
                        .graphicsLayer { rotationZ = spin },
                    strokeWidth = 2.2f
                )
            }
        }
    }
}

/**
 * 首页两个主控制按钮：空调（紫色高亮=已开启）、尾门（琥珀色高亮=已打开）。
 * 未激活时用中性表面 + 图标色块，激活后整块填充高亮，状态一眼可辨。
 */
@Composable
private fun MainControlButton(
    scope: WatchFrameScope,
    modifier: Modifier,
    icon: WatchIcon,
    title: String,
    subtitle: String,
    active: Boolean,
    amberWhenActive: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(scope.d(17f))
    val brush: Brush
    val borderColor: Color
    val contentColor: Color
    val iconTint: Color
    val iconBg: Color
    val subtitleColor: Color
    val shadowColor: Color
    if (active) {
        if (amberWhenActive) {
            brush = Brush.horizontalGradient(
                listOf(WatchColors.AmberDeep, Color(0xFFE99A2C), WatchColors.Amber)
            )
            borderColor = Color(0xFFFFD48E).copy(alpha = 0.7f)
            contentColor = Color(0xFF221403)
            iconTint = contentColor
            iconBg = contentColor.copy(alpha = 0.14f)
            subtitleColor = contentColor.copy(alpha = 0.74f)
            shadowColor = WatchColors.AmberDeep
        } else {
            brush = Brush.horizontalGradient(
                listOf(WatchColors.BrandDeep, WatchColors.Brand, WatchColors.BrandLight)
            )
            borderColor = WatchColors.BrandLight.copy(alpha = 0.65f)
            contentColor = Color.White
            iconTint = Color.White
            iconBg = Color.White.copy(alpha = 0.2f)
            subtitleColor = Color.White.copy(alpha = 0.86f)
            shadowColor = WatchColors.Brand
        }
    } else {
        brush = Brush.verticalGradient(listOf(WatchColors.SurfaceTop, WatchColors.Surface))
        borderColor = WatchColors.SurfaceBorder
        contentColor = WatchColors.TextPrimary
        iconTint = WatchColors.BrandLight
        iconBg = WatchColors.BrandLight.copy(alpha = 0.14f)
        subtitleColor = WatchColors.TextSecondary
        shadowColor = Color.Transparent
    }
    val shadowModifier = if (active) {
        Modifier.shadow(
            elevation = scope.d(10f),
            shape = shape,
            ambientColor = shadowColor,
            spotColor = shadowColor
        )
    } else {
        Modifier
    }
    Pressable(
        modifier = modifier
            .then(shadowModifier)
            .clip(shape)
            .background(brush)
            .border(scope.d(1f), borderColor, shape),
        enabled = enabled,
        pressedScale = 0.93f,
        contentDescription = "$title，$subtitle",
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(scope.d(22f))
                        .clip(CircleShape)
                        .background(iconBg),
                    contentAlignment = Alignment.Center
                ) {
                    WatchIconView(
                        icon = icon,
                        tint = iconTint,
                        modifier = Modifier.size(scope.d(13f)),
                        strokeWidth = 2.1f
                    )
                }
                Spacer(modifier = Modifier.width(scope.d(4.5f)))
                Text(
                    text = title,
                    color = contentColor,
                    fontSize = scope.fs(12.5f),
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = scope.fs(15f),
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(scope.d(2.5f)))
            Text(
                text = subtitle,
                color = subtitleColor,
                fontSize = scope.fs(9.2f),
                fontWeight = FontWeight.Medium,
                lineHeight = scope.fs(11f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = scope.d(3f))
            )
        }
    }
}

@Composable
private fun ControlsPage(
    scope: WatchFrameScope,
    state: WatchUiState,
    pageCount: Int,
    viewModel: WatchViewModel
) {
    val overview = state.overview
    Box(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "车控",
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = scope.y(32f)),
            color = WatchColors.TextPrimary.copy(alpha = 0.88f),
            fontSize = scope.fs(14f),
            fontWeight = FontWeight.SemiBold,
            letterSpacing = scope.fs(1.4f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )

        val locked = overview?.doorLocked
        val lockAction = WatchText.lockAction(locked)
        ControlRow(
            scope = scope,
            top = 61f,
            icon = if (locked == false) WatchIcon.UNLOCK else WatchIcon.LOCK,
            accent = when (locked) {
                true -> WatchColors.Mint
                false -> WatchColors.Amber
                null -> WatchColors.TextTertiary
            },
            title = "车锁",
            subtitle = WatchText.lockStateLabel(locked),
            trailing = when (lockAction) {
                WatchAction.UNLOCK -> "解锁"
                WatchAction.LOCK -> "锁车"
                else -> "未知"
            },
            enabled = lockAction != null && !state.busy,
            onClick = { lockAction?.let(viewModel::requestAction) }
        )

        val windowsAction = WatchText.windowAction(overview?.windowsClosed)
        ControlRow(
            scope = scope,
            top = 111f,
            icon = WatchIcon.WINDOW,
            accent = when (overview?.windowsClosed) {
                true -> WatchColors.Mint
                false -> WatchColors.Amber
                null -> WatchColors.TextTertiary
            },
            title = "车窗",
            subtitle = WatchText.windowStateLabel(overview?.windowsClosed),
            trailing = if (windowsAction == WatchAction.WINDOW_OPEN) "打开" else "关闭",
            enabled = overview != null && !state.busy,
            onClick = { viewModel.requestAction(windowsAction) }
        )

        ControlRow(
            scope = scope,
            top = 161f,
            icon = WatchIcon.BOLT,
            accent = WatchColors.BrandLight,
            title = "闪灯鸣笛",
            subtitle = "寻车时使用",
            trailing = "执行",
            enabled = overview != null && !state.busy,
            onClick = { viewModel.requestAction(WatchAction.FLASH_HORN) }
        )

        if (state.busy) {
            BusyOverlay(scope = scope)
        }

        PageDots(scope = scope, count = pageCount, current = 1)
    }
}

/** 演示模式页（仅 debug 构建可达）：一个开关控制是否展示本地模拟车况。 */
@Composable
private fun DemoPage(
    scope: WatchFrameScope,
    state: WatchUiState,
    onToggleDemo: (Boolean) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "演示模式",
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = scope.y(32f)),
            color = WatchColors.TextPrimary.copy(alpha = 0.88f),
            fontSize = scope.fs(14f),
            fontWeight = FontWeight.SemiBold,
            letterSpacing = scope.fs(1.4f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )

        val shape = RoundedCornerShape(scope.d(24f))
        Pressable(
            modifier = Modifier
                .offset(x = scope.x(38f), y = scope.y(62f))
                .size(width = scope.d(164f), height = scope.d(114f))
                .clip(shape)
                .background(Brush.verticalGradient(listOf(WatchColors.SurfaceTop, WatchColors.Surface)))
                .border(
                    scope.d(1f),
                    if (state.demoMode) WatchColors.BrandLight.copy(alpha = 0.58f) else WatchColors.SurfaceBorder,
                    shape
                ),
            pressedScale = 0.96f,
            contentDescription = if (state.demoMode) "演示数据已开启，点击关闭" else "演示数据已关闭，点击开启",
            onClick = { onToggleDemo(!state.demoMode) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = scope.d(12f)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WatchIconView(
                        icon = WatchIcon.INFO,
                        tint = if (state.demoMode) WatchColors.BrandLight else WatchColors.TextSecondary,
                        modifier = Modifier.size(scope.d(15f)),
                        strokeWidth = 2.0f
                    )
                    Spacer(modifier = Modifier.width(scope.d(5f)))
                    Text(
                        text = "演示数据",
                        color = WatchColors.TextPrimary,
                        fontSize = scope.fs(14f),
                        fontWeight = FontWeight.Bold,
                        lineHeight = scope.fs(17f),
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.height(scope.d(3f)))
                Box(
                    modifier = Modifier.height(scope.d(31f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (state.demoMode) {
                            "已开启，展示模拟车况\n车控仅本地演示，不连接车云"
                        } else {
                            "已关闭，使用手机同步的车况"
                        },
                        color = if (state.demoMode) WatchColors.BrandLight else WatchColors.TextSecondary,
                        fontSize = scope.fs(9.5f),
                        lineHeight = scope.fs(12f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(scope.d(7f)))
                WatchToggle(scope = scope, checked = state.demoMode)
            }
        }

        Text(
            text = "仅调试版本可用",
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = scope.y(184f)),
            color = WatchColors.TextTertiary,
            fontSize = scope.fs(9.2f),
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1
        )

        PageDots(scope = scope, count = 3, current = 2)
    }
}

@Composable
private fun ControlRow(
    scope: WatchFrameScope,
    top: Float,
    icon: WatchIcon,
    accent: Color,
    title: String,
    subtitle: String,
    trailing: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(scope.d(23f))
    Pressable(
        modifier = Modifier
            .offset(x = scope.x(40f), y = scope.y(top))
            .size(width = scope.d(160f), height = scope.d(46f))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(WatchColors.SurfaceTop, WatchColors.Surface)))
            .border(scope.d(1f), WatchColors.SurfaceBorder, shape),
        enabled = enabled,
        pressedScale = 0.95f,
        contentDescription = "$title，$subtitle，$trailing",
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = scope.d(8f)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(scope.d(30f))
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                WatchIconView(
                    icon = icon,
                    tint = accent,
                    modifier = Modifier.size(scope.d(16f)),
                    strokeWidth = 2.0f
                )
            }
            Spacer(modifier = Modifier.width(scope.d(7f)))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = WatchColors.TextPrimary,
                    fontSize = scope.fs(12.6f),
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = scope.fs(15f),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(scope.d(1f)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(scope.d(4.5f))
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Spacer(modifier = Modifier.width(scope.d(4f)))
                    Text(
                        text = subtitle,
                        color = WatchColors.TextSecondary,
                        fontSize = scope.fs(9.4f),
                        lineHeight = scope.fs(11.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(scope.d(3f)))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (enabled) WatchColors.BrandLight.copy(alpha = 0.15f)
                        else WatchColors.SurfaceBorder.copy(alpha = 0.35f)
                    )
                    .border(
                        scope.d(1f),
                        if (enabled) WatchColors.BrandLight.copy(alpha = 0.34f) else WatchColors.SurfaceBorder,
                        RoundedCornerShape(50)
                    )
                    .padding(horizontal = scope.d(9f), vertical = scope.d(5f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = trailing,
                    color = if (enabled) WatchColors.BrandLight else WatchColors.TextTertiary,
                    fontSize = scope.fs(10.4f),
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = scope.fs(12f),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BusyOverlay(scope: WatchFrameScope) {
    val shape = RoundedCornerShape(scope.d(24f))
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB805060A))
            .zIndex(6f),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .shadow(scope.d(16f), shape, ambientColor = WatchColors.Brand, spotColor = WatchColors.Brand)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(WatchColors.SurfaceTop, WatchColors.Surface)))
                .border(scope.d(1f), WatchColors.SurfaceBorder, shape)
                .padding(horizontal = scope.d(20f), vertical = scope.d(15f)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(scope.d(24f)),
                color = WatchColors.BrandLight,
                trackColor = WatchColors.Track,
                strokeWidth = scope.d(2.4f)
            )
            Spacer(modifier = Modifier.height(scope.d(9f)))
            Text(
                text = "正在发送指令",
                color = WatchColors.TextPrimary,
                fontSize = scope.fs(12.5f),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(scope.d(2f)))
            Text(
                text = "请稍候，不要重复操作",
                color = WatchColors.TextSecondary,
                fontSize = scope.fs(9.4f),
                maxLines = 1
            )
        }
    }
}

/**
 * 二级页（空调 / 确认）的统一容器：支持向右或向下拖动关闭，松手未过阈值则回弹。
 * 与 Wear OS 的返回手势方向一致，减少在小屏上找“取消”的成本。
 */
@Composable
private fun DismissibleSheet(
    scope: WatchFrameScope,
    enabled: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val settle = spring<Float>(dampingRatio = 0.86f, stiffness = 520f)
    val offsetX by animateFloatAsState(targetValue = dragX, animationSpec = settle, label = "sheetDragX")
    val offsetY by animateFloatAsState(targetValue = dragY, animationSpec = settle, label = "sheetDragY")
    val threshold = scope.d(52f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragX = (dragX + amount.x).coerceAtLeast(0f)
                        dragY = (dragY + amount.y).coerceAtLeast(0f)
                    },
                    onDragEnd = {
                        if (maxOf(dragX, dragY) >= threshold.toPx()) {
                            // 保持位移交给退出动画，视觉上像把页面“推走”
                            onDismiss()
                        } else {
                            dragX = 0f
                            dragY = 0f
                        }
                    },
                    onDragCancel = {
                        dragX = 0f
                        dragY = 0f
                    }
                )
            }
            .graphicsLayer {
                translationX = offsetX
                translationY = offsetY
                val progress = (maxOf(offsetX, offsetY) / (size.width * 0.6f + 1f)).coerceIn(0f, 1f)
                alpha = 1f - progress * 0.35f
                scaleX = 1f - progress * 0.05f
                scaleY = 1f - progress * 0.05f
            }
    ) {
        content()
    }
}

// ---------------------------------------------------------------------------
// 空调控制页
// ---------------------------------------------------------------------------

@Composable
private fun AirScreen(
    scope: WatchFrameScope,
    state: WatchUiState,
    viewModel: WatchViewModel
) {
    val overview = state.overview
    val airOn = overview?.airOn
    val currentTemp = overview?.airTempInt
    val draft = state.airDraftTemp
    val actionLabel = WatchText.airActionLabel(overview, draft)
    val turningOff = airOn == true && currentTemp == draft
    val stateText = when (airOn) {
        true -> "已开启"
        false -> "已关闭"
        null -> "状态未知"
    }
    val stateTint = when (airOn) {
        true -> WatchColors.Mint
        false -> WatchColors.TextSecondary
        null -> WatchColors.TextTertiary
    }
    // 每次调温给数字一点弹性，点按更有“拨动”的手感。
    val pop = remember { Animatable(1f) }
    LaunchedEffect(draft) {
        pop.snapTo(0.9f)
        pop.animateTo(1f, animationSpec = spring(dampingRatio = 0.55f, stiffness = 720f))
    }

    DismissibleSheet(scope = scope, enabled = !state.busy, onDismiss = viewModel::cancelSheet) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = scope.y(30f))
                    .height(scope.d(20f)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                WatchIconView(
                    icon = WatchIcon.AC,
                    tint = if (airOn == true) WatchColors.BrandLight else WatchColors.TextSecondary,
                    modifier = Modifier.size(scope.d(14f)),
                    strokeWidth = 2.1f
                )
                Spacer(modifier = Modifier.width(scope.d(6f)))
                Text(
                    text = "空调",
                    color = WatchColors.TextPrimary.copy(alpha = 0.92f),
                    fontSize = scope.fs(14f),
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = scope.fs(1.2f),
                    lineHeight = scope.fs(17f),
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = scope.y(52f))
                    .height(scope.d(18f)),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(stateTint.copy(alpha = 0.13f))
                        .padding(horizontal = scope.d(7f), vertical = scope.d(2.5f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(scope.d(4.6f))
                            .clip(CircleShape)
                            .background(stateTint)
                    )
                    Spacer(modifier = Modifier.width(scope.d(4f)))
                    Text(
                        text = stateText,
                        color = stateTint,
                        fontSize = scope.fs(9.4f),
                        fontWeight = FontWeight.Medium,
                        lineHeight = scope.fs(11f),
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = scope.y(73f))
                    .height(scope.d(56f)),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                    },
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = draft.toString(),
                        color = WatchColors.TextPrimary,
                        fontSize = scope.fs(52f),
                        fontWeight = FontWeight.Bold,
                        lineHeight = scope.fs(54f),
                        letterSpacing = scope.fs(-1.5f),
                        maxLines = 1
                    )
                    Text(
                        text = "°C",
                        color = WatchColors.TextSecondary,
                        fontSize = scope.fs(17f),
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = scope.fs(20f),
                        modifier = Modifier.padding(top = scope.d(7f), start = scope.d(1f))
                    )
                }
            }

            Text(
                text = if (airOn == true) "目标温度" else "设定温度",
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = scope.y(129f)),
                color = WatchColors.TextTertiary,
                fontSize = scope.fs(9.4f),
                fontWeight = FontWeight.Medium,
                letterSpacing = scope.fs(0.8f),
                textAlign = TextAlign.Center,
                maxLines = 1
            )

            CircleIconButton(
                scope = scope,
                icon = WatchIcon.MINUS,
                enabled = !state.busy && draft > 16,
                contentDescription = "降低温度",
                onClick = { viewModel.changeAirTemp(-1) },
                modifier = Modifier.offset(x = scope.x(16f), y = scope.y(77f))
            )

            CircleIconButton(
                scope = scope,
                icon = WatchIcon.PLUS,
                enabled = !state.busy && draft < 32,
                contentDescription = "升高温度",
                onClick = { viewModel.changeAirTemp(1) },
                modifier = Modifier.offset(x = scope.x(178f), y = scope.y(77f))
            )

            WatchPillButton(
                scope = scope,
                label = actionLabel,
                style = if (turningOff) PillStyle.GLASS else PillStyle.PRIMARY,
                leadingIcon = when {
                    turningOff -> WatchIcon.POWER
                    airOn == true -> WatchIcon.CHECK
                    else -> WatchIcon.POWER
                },
                busy = state.busy,
                busyLabel = "发送中",
                enabled = !state.busy,
                onClick = viewModel::submitAir,
                modifier = Modifier.offset(x = scope.x(54f), y = scope.y(152f)),
                width = 132f,
                height = 42f
            )

            if (airOn == true && currentTemp != draft && !state.busy) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = scope.y(198f))
                        .height(scope.d(20f)),
                    contentAlignment = Alignment.Center
                ) {
                    val chipShape = RoundedCornerShape(50)
                    Pressable(
                        modifier = Modifier
                            .clip(chipShape)
                            .background(WatchColors.Surface.copy(alpha = 0.72f))
                            .border(scope.d(1f), WatchColors.SurfaceBorder.copy(alpha = 0.9f), chipShape)
                            .padding(horizontal = scope.d(10f), vertical = scope.d(4f)),
                        pressedScale = 0.95f,
                        contentDescription = "不调温，直接关闭空调",
                        onClick = viewModel::turnOffAirDirect
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WatchIconView(
                                icon = WatchIcon.POWER,
                                tint = WatchColors.TextSecondary,
                                modifier = Modifier.size(scope.d(10f)),
                                strokeWidth = 2.2f
                            )
                            Spacer(modifier = Modifier.width(scope.d(4f)))
                            Text(
                                text = "直接关闭空调",
                                color = WatchColors.TextSecondary,
                                fontSize = scope.fs(9.6f),
                                fontWeight = FontWeight.Medium,
                                lineHeight = scope.fs(11.5f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 安全确认页（尾门 / 解锁 / 开窗）
// ---------------------------------------------------------------------------

@Composable
private fun ConfirmScreen(
    scope: WatchFrameScope,
    state: WatchUiState,
    action: WatchAction,
    viewModel: WatchViewModel
) {
    val isTailgate = action == WatchAction.TAILGATE_OPEN || action == WatchAction.TAILGATE_CLOSE
    val icon = when (action) {
        WatchAction.TAILGATE_OPEN, WatchAction.TAILGATE_CLOSE -> WatchIcon.TAILGATE
        WatchAction.UNLOCK -> WatchIcon.UNLOCK
        WatchAction.WINDOW_OPEN -> WatchIcon.WINDOW
        else -> WatchIcon.WARNING
    }
    val accent = if (isTailgate) WatchColors.Amber else WatchColors.BrandLight
    val confirmStyle = if (isTailgate) PillStyle.AMBER else PillStyle.PRIMARY
    val confirmLabel = when (action) {
        WatchAction.TAILGATE_OPEN -> "确认打开"
        WatchAction.TAILGATE_CLOSE -> "确认关闭"
        WatchAction.UNLOCK -> "确认解锁"
        WatchAction.WINDOW_OPEN -> "确认打开"
        else -> "确认"
    }

    DismissibleSheet(scope = scope, enabled = !state.busy, onDismiss = viewModel::cancelSheet) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .offset(x = scope.x(93f), y = scope.y(49f))
                    .size(scope.d(54f))
                    .shadow(
                        scope.d(12f),
                        CircleShape,
                        ambientColor = accent.copy(alpha = 0.7f),
                        spotColor = accent.copy(alpha = 0.7f)
                    )
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.13f))
                    .border(scope.d(1f), accent.copy(alpha = 0.36f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                WatchIconView(
                    icon = icon,
                    tint = accent,
                    modifier = Modifier.size(scope.d(25f)),
                    strokeWidth = 1.9f
                )
            }

            Text(
                text = action.confirmTitle,
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = scope.y(112f)),
                color = WatchColors.TextPrimary,
                fontSize = scope.fs(17.5f),
                fontWeight = FontWeight.Bold,
                lineHeight = scope.fs(21f),
                textAlign = TextAlign.Center,
                maxLines = 1
            )

            Text(
                text = action.confirmSubtitle,
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = scope.y(137f))
                    .padding(horizontal = scope.d(38f)),
                color = WatchColors.TextSecondary,
                fontSize = scope.fs(10.2f),
                lineHeight = scope.fs(13.4f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            WatchPillButton(
                scope = scope,
                label = "取消",
                style = PillStyle.GLASS,
                enabled = !state.busy,
                onClick = viewModel::cancelSheet,
                modifier = Modifier.offset(x = scope.x(46f), y = scope.y(172f)),
                width = 72f,
                height = 42f
            )

            WatchPillButton(
                scope = scope,
                label = confirmLabel,
                style = confirmStyle,
                busy = state.busy,
                busyLabel = "发送中",
                enabled = !state.busy,
                onClick = viewModel::confirmPending,
                modifier = Modifier.offset(x = scope.x(122f), y = scope.y(172f)),
                width = 72f,
                height = 42f
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 引导 / 加载 / 错误态
// ---------------------------------------------------------------------------

@Composable
private fun LoadingScreen(scope: WatchFrameScope) {
    val angle = rememberOrbitAngle(running = true)
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .offset(x = scope.x(84f), y = scope.y(60f))
                .size(scope.d(72f)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = scope.d(2.4f).toPx()
                val inset = stroke * 1.6f
                drawArc(
                    color = WatchColors.Track,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, WatchColors.BrandLight, WatchColors.Cyan),
                        center = Offset(size.width / 2f, size.height / 2f)
                    ),
                    startAngle = angle - 90f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
        }
        Box(
            modifier = Modifier
                .offset(x = scope.x(96f), y = scope.y(72f))
                .size(scope.d(48f))
                .shadow(scope.d(12f), CircleShape, ambientColor = WatchColors.Brand, spotColor = WatchColors.Brand)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(WatchColors.BrandDeep, WatchColors.Brand, WatchColors.BrandLight)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            WatchIconView(
                icon = WatchIcon.CAR,
                tint = Color.White,
                modifier = Modifier.size(scope.d(26f)),
                strokeWidth = 1.8f
            )
        }

        Text(
            text = "正在同步车况",
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = scope.y(149f)),
            color = WatchColors.TextPrimary,
            fontSize = scope.fs(14.5f),
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Text(
            text = "电量 · 续航 · 车控",
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = scope.y(171f)),
            color = WatchColors.TextTertiary,
            fontSize = scope.fs(10.5f),
            letterSpacing = scope.fs(0.8f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun OnboardingScreen(
    scope: WatchFrameScope,
    state: WatchUiState,
    onRetrySync: () -> Unit,
    onEnableDemo: () -> Unit
) {
    val angle = rememberOrbitAngle(running = true)
    Box(modifier = Modifier.fillMaxSize()) {
        // 旋转轨道 + 品牌渐变车标
        Box(
            modifier = Modifier
                .offset(x = scope.x(93f), y = scope.y(25f))
                .size(scope.d(54f)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = scope.d(1.8f).toPx()
                val inset = stroke * 1.5f
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(
                    color = WatchColors.SurfaceBorder.copy(alpha = 0.7f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = WatchColors.BrandLight,
                    startAngle = angle,
                    sweepAngle = 88f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke * 1.15f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = WatchColors.Cyan.copy(alpha = 0.75f),
                    startAngle = angle + 170f,
                    sweepAngle = 42f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
        }
        Box(
            modifier = Modifier
                .offset(x = scope.x(99f), y = scope.y(31f))
                .size(scope.d(42f))
                .shadow(scope.d(12f), CircleShape, ambientColor = WatchColors.Brand, spotColor = WatchColors.Brand)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(WatchColors.BrandDeep, WatchColors.Brand, WatchColors.BrandLight)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            WatchIconView(
                icon = WatchIcon.CAR,
                tint = Color.White,
                modifier = Modifier.size(scope.d(23f)),
                strokeWidth = 1.9f
            )
        }

        Text(
            text = "连接你的爱车",
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = scope.y(82f)),
            color = WatchColors.TextPrimary,
            fontSize = scope.fs(16.5f),
            fontWeight = FontWeight.Bold,
            lineHeight = scope.fs(20f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Text(
            text = "请在手机 App 登录后\n车况会自动同步到手表",
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = scope.y(104f)),
            color = WatchColors.TextSecondary,
            fontSize = scope.fs(10.4f),
            lineHeight = scope.fs(13.2f),
            textAlign = TextAlign.Center,
            maxLines = 2
        )

        if (state.syncHint != null) {
            Text(
                text = state.syncHint,
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = scope.y(133f))
                    .padding(horizontal = scope.d(38f)),
                color = WatchColors.Amber,
                fontSize = scope.fs(9.2f),
                lineHeight = scope.fs(10.8f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        WatchPillButton(
            scope = scope,
            label = "重新同步",
            style = PillStyle.PRIMARY,
            leadingIcon = WatchIcon.REFRESH,
            busy = state.syncBusy,
            busyLabel = "同步中",
            enabled = !state.syncBusy,
            onClick = onRetrySync,
            modifier = Modifier.offset(x = scope.x(60f), y = scope.y(156f)),
            width = 120f,
            height = 40f,
            contentDescription = "请手机重新发送登录状态"
        )

        // 未配对手机时的出口：直接打开演示模式看完整界面（仅 debug 构建显示）。
        if (BuildConfig.DEBUG) {
            val rowShape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .offset(x = scope.x(66f), y = scope.y(200f))
                    .size(width = scope.d(108f), height = scope.d(26f))
                    .clip(rowShape)
                    .background(WatchColors.Surface.copy(alpha = 0.78f))
                    .border(scope.d(1f), WatchColors.SurfaceBorder, rowShape)
            ) {
                Pressable(
                    modifier = Modifier.fillMaxSize(),
                    pressedScale = 0.96f,
                    contentDescription = "演示模式，开启后可查看模拟车况",
                    onClick = {
                        if (!state.syncBusy) onEnableDemo()
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = scope.d(6f)),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "演示模式",
                            color = WatchColors.TextSecondary,
                            fontSize = scope.fs(10f),
                            fontWeight = FontWeight.Medium,
                            lineHeight = scope.fs(12f),
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(scope.d(6f)))
                        WatchToggle(scope = scope, checked = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageScreen(
    scope: WatchFrameScope,
    icon: WatchIcon,
    accent: Color,
    title: String,
    message: String,
    messageColor: Color,
    buttonLabel: String,
    buttonIcon: WatchIcon?,
    buttonStyle: PillStyle,
    busy: Boolean,
    busyLabel: String,
    onAction: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .offset(x = scope.x(96f), y = scope.y(48f))
                .size(scope.d(48f))
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.13f))
                .border(scope.d(1f), accent.copy(alpha = 0.34f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            WatchIconView(
                icon = icon,
                tint = accent,
                modifier = Modifier.size(scope.d(23f)),
                strokeWidth = 2.0f
            )
        }

        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = scope.y(104f)),
            color = WatchColors.TextPrimary,
            fontSize = scope.fs(16.5f),
            fontWeight = FontWeight.Bold,
            lineHeight = scope.fs(20f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )

        Text(
            text = message,
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = scope.y(129f))
                .padding(horizontal = scope.d(42f)),
            color = messageColor,
            fontSize = scope.fs(10.8f),
            lineHeight = scope.fs(14f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        WatchPillButton(
            scope = scope,
            label = buttonLabel,
            style = buttonStyle,
            leadingIcon = buttonIcon,
            busy = busy,
            busyLabel = busyLabel,
            enabled = !busy,
            onClick = onAction,
            modifier = Modifier.offset(x = scope.x(57f), y = scope.y(170f)),
            width = 126f,
            height = 42f
        )
    }
}
