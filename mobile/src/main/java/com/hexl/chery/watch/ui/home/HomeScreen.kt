package com.hexl.chery.watch.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hexl.chery.watch.data.AuthSession
import com.hexl.chery.watch.data.CommandLogEntry
import com.hexl.chery.watch.data.ControlAction
import com.hexl.chery.watch.data.LoginMode
import com.hexl.chery.watch.data.RangeMode
import com.hexl.chery.watch.data.SeatMode
import com.hexl.chery.watch.data.TravelReservation
import com.hexl.chery.watch.data.TyreInfo
import com.hexl.chery.watch.data.VehicleRepository
import com.hexl.chery.watch.ui.widgets.WidgetManageScreen
import com.hexl.chery.watch.widget.WidgetSnapshot
import com.hexl.chery.watch.widget.WidgetStore
import com.hexl.chery.watch.widget.WidgetSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.hexl.chery.watch.ui.theme.AppTheme
import com.hexl.chery.watch.ui.theme.DialogSystemBars

enum class HomeTab { HOME, TRIPS, MINE }

@Composable
fun HomeRoot(
    homeViewModel: HomeViewModel,
    session: AuthSession,
    onLogout: () -> Unit,
    vehicleContent: @Composable () -> Unit
) {
    val state by homeViewModel.uiState.collectAsStateWithLifecycle()
    val onEvent: (HomeEvent) -> Unit = homeViewModel::onEvent
    val snackbarHostState = remember { SnackbarHostState() }
    var tab by remember { mutableStateOf(HomeTab.HOME) }
    var showWidgetManage by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        homeViewModel.effects.collect { effect ->
            when (effect) {
                is HomeEffect.Message -> snackbarHostState.showSnackbar(effect.text)
            }
        }
    }

    // 车况刷新后同步一份快照给桌面小组件，并刷新已添加的小组件。
    LaunchedEffect(
        state.homeData?.overview,
        state.selectedVin,
        state.selectedVehicle?.name,
        state.customName,
        state.rangeMode
    ) {
        val overview = state.homeData?.overview ?: return@LaunchedEffect
        val vin = state.selectedVin ?: return@LaunchedEffect
        val vehicle = state.selectedVehicle
        withContext(Dispatchers.IO) {
            WidgetStore(context).saveSnapshot(
                WidgetSnapshot.fromOverview(
                    vin = vin,
                    vehicleName = state.customName ?: vehicle?.name.orEmpty(),
                    plate = vehicle?.plate.orEmpty(),
                    overview = overview,
                    rangeMode = state.rangeMode
                )
            )
            WidgetSync.updateAll(context)
        }
    }

    state.pendingConfirm?.let { action ->
        AlertDialog(
            onDismissRequest = { homeViewModel.onEvent(HomeEvent.DismissConfirm) },
            shape = RoundedCornerShape(24.dp),
            containerColor = AppTheme.palette.cardBg,
            title = { Text("确认${action.label}") },
            text = { Text("将向车辆下发「${action.label}」指令，请确认车辆周边安全。") },
            confirmButton = {
                TextButton(onClick = { homeViewModel.onEvent(HomeEvent.ConfirmControl) }) { Text("确认") }
            },
            dismissButton = {
                TextButton(onClick = { homeViewModel.onEvent(HomeEvent.DismissConfirm) }) { Text("取消") }
            }
        )
    }

    state.openFunction?.let { function ->
        FunctionSheet(function, state, onEvent)
    }

    if (state.showTravelReservation) {
        TravelReservationSheet(state, onEvent)
    }

    if (state.showCommandLog) {
        BackHandler { onEvent(HomeEvent.CloseCommandLog) }
        CommandLogScreen(state, onEvent)
    } else if (state.showTyreDetails) {
        BackHandler { onEvent(HomeEvent.CloseTyreDetails) }
        TyreDetailsScreen(state, onEvent)
    } else if (showWidgetManage) {
        BackHandler { showWidgetManage = false }
        WidgetManageScreen(onBack = { showWidgetManage = false })
    } else {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = AppTheme.palette.pageBg,
            bottomBar = {
                HomeBottomBar(tab = tab, onSelect = { next ->
                    tab = next
                    if (next == HomeTab.MINE) onEvent(HomeEvent.LoadTripRecordState)
                })
            }
        ) { innerPadding ->
            Box(modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)) {
                when (tab) {
                    HomeTab.HOME -> HomeDashboard(state, onEvent, onLogout)
                    HomeTab.TRIPS -> vehicleContent()
                    HomeTab.MINE -> MineScreen(
                        session = session,
                        vin = state.selectedVin.orEmpty(),
                        state = state,
                        onEvent = onEvent,
                        onLogout = onLogout,
                        onOpenWidgets = { showWidgetManage = true }
                    )
                }
            }
        }
    }
}

/** 悬浮胶囊式底部导航，和登录页的白色大圆角卡片保持同一种视觉语言。 */
@Composable
private fun HomeBottomBar(tab: HomeTab, onSelect: (HomeTab) -> Unit) {
    val palette = AppTheme.palette
    val items = listOf(
        Triple(HomeTab.HOME, "首页", "home"),
        Triple(HomeTab.TRIPS, "行程", "route"),
        Triple(HomeTab.MINE, "我的", "user")
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(palette.cardBg)
                .border(1.dp, palette.line, RoundedCornerShape(26.dp))
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items.forEach { (item, label, icon) ->
                val selected = tab == item
                val content = if (selected) palette.accentText else palette.sub
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(21.dp))
                        .background(if (selected) palette.accentSoft else Color.Transparent)
                        .clickable { onSelect(item) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    LineIcon(icon, content, Modifier.size(20.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(
                        label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = content
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeDashboard(
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
    onLogout: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(230.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            AppTheme.palette.accentSoft,
                            AppTheme.palette.pageBg.copy(alpha = 0f)
                        )
                    )
                )
        )
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { onEvent(HomeEvent.Refresh) },
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val subtitle = listOfNotNull(
                            state.overview?.inCarTemp?.let { "车内：${Math.round(it)}°" },
                            state.weather?.currentTempC?.let { "车外：${Math.round(it)}°" }
                        ).joinToString(" · ").ifEmpty { "早上好，今天也要安全出行" }
                        Text(
                            subtitle,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .clickable { onEvent(HomeEvent.OpenCommandLog) },
                        contentAlignment = Alignment.Center
                    ) {
                        LineIcon(
                            "bell",
                            MaterialTheme.colorScheme.onSecondaryContainer,
                            Modifier.size(20.dp)
                        )
                        // 有未读指令时挂一个小红点，提示这里可以点开看历史。
                        if (state.commandLog.isNotEmpty() && !state.commandLogRead) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 8.dp, end = 9.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.error)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                VehicleOverviewCard(state, onEvent)

                state.error?.let { error ->
                    Spacer(Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            error,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        // 会话过期时给一个直接出口，免得用户找不到“我的 → 退出登录”。
                        if (error.contains("登录已失效")) {
                            TextButton(onClick = onLogout) {
                                Text(
                                    "重新登录",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))
                VehicleFunctions(state, onEvent)

                Spacer(Modifier.height(22.dp))
                QuickControls(state, onEvent)

                Spacer(Modifier.height(18.dp))
                TyrePressureCard(state, onEvent)

                state.commandResult?.let { result ->
                    Spacer(Modifier.height(12.dp))
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "最近指令：${result.status}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(result.detail, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "票据：${result.ticket}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (state.showVehicleLocation) {
        VehicleLocationDialog(state, onEvent)
    }
    if (state.showChargingDetails) {
        ChargingStatusDialog(state, onEvent)
    }
}

@Composable
private fun VehicleOverviewCard(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val vehicle = state.selectedVehicle
    val overview = state.homeData?.overview
    val charging = overview?.charging == true
    var showPicker by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .then(
                if (charging) {
                    Modifier.clickable { onEvent(HomeEvent.OpenChargingDetails) }
                } else {
                    Modifier
                }
            ),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = AppTheme.palette.cardBg),
        border = BorderStroke(1.dp, AppTheme.palette.line),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            val locked = overview?.doorLocked
            val online = overview?.online
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "车辆状态",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    when (online) {
                                        true -> Color(0xFF22C55E)
                                        false -> Color(0xFFB0B3BE)
                                        null -> Color(0xFFD9DBE3)
                                    }
                                )
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            when (online) {
                                true -> "在线"
                                false -> "离线"
                                null -> "同步中"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (charging) {
                            Spacer(Modifier.width(7.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(AppTheme.palette.success.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LineIcon("bolt", AppTheme.palette.success, Modifier.size(11.dp))
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    "充电中",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppTheme.palette.success
                                )
                            }
                        }
                    }
                    val plate = vehicle?.plate?.takeIf { it.isNotBlank() }
                    Text(
                        plate ?: "实时车况概览",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                val lockText = when (locked) {
                    true -> "已锁车"
                    false -> "已解锁"
                    null -> "状态未知"
                }
                val lockIcon = if (locked == false) "unlock" else "lock"
                val lockContainer = when (locked) {
                    true -> MaterialTheme.colorScheme.primaryContainer
                    false -> MaterialTheme.colorScheme.tertiaryContainer
                    null -> MaterialTheme.colorScheme.surfaceContainerHighest
                }
                val lockContent = when (locked) {
                    true -> MaterialTheme.colorScheme.onPrimaryContainer
                    false -> MaterialTheme.colorScheme.onTertiaryContainer
                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(lockContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    LineIcon(lockIcon, lockContent, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        lockText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = lockContent
                    )
                }
            }

            if (state.vehicles.size > 1) {
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showPicker = true }
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        "切换车辆",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LineIcon(
                        "chevron_right",
                        MaterialTheme.colorScheme.primary,
                        Modifier.size(14.dp)
                    )
                }
            }

            if (state.isLoading && overview == null) {
                Spacer(Modifier.height(12.dp))
                LinearProgress()
            }

            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Spacer(Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Metric(
                    if (state.rangeMode == RangeMode.CLTC) "续航里程 · CLTC" else "续航里程",
                    state.selectedRangeKm?.let { "${round(it)} km" } ?: "--"
                )
                VerticalDivider()
                Metric(
                    if (overview?.isEnergyBattery == false) "剩余油量" else "剩余电量",
                    overview?.energyPercent?.let { "${round(it)}%" } ?: "--")
                VerticalDivider()
                Metric("总里程", overview?.odometerKm?.let { "${round(it)} km" } ?: "--")
            }
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "续航显示",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                RangeModeToggle(
                    selected = state.rangeMode,
                    onSelect = { onEvent(HomeEvent.RangeModeChanged(it)) }
                )
            }
        }
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = AppTheme.palette.cardBg,
            title = { Text("选择车辆") },
            text = {
                Column {
                    state.vehicles.forEach { v ->
                        TextButton(onClick = {
                            onEvent(HomeEvent.VehicleSelected(v.vin))
                            showPicker = false
                        }) {
                            Text(if (v.vin == state.selectedVin) "${v.name}（已选择）" else v.name)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPicker = false }) { Text("关闭") } }
        )
    }
}

@Composable
private fun LinearProgress() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
    )
}

@Composable
private fun VerticalDivider() {
    Box(
        Modifier
            .padding(horizontal = 8.dp)
            .width(1.dp)
            .height(24.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

@Composable
private fun RowScope.Metric(label: String, value: String) {
    Column(modifier = Modifier.weight(1f)) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(3.dp))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** 续航口径分段切换：综合剩余续航 / CLTC 标称续航。 */
@Composable
private fun RangeModeToggle(selected: RangeMode, onSelect: (RangeMode) -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(2.dp)
    ) {
        RangeMode.entries.forEach { mode ->
            val active = mode == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.primary else Color.Transparent
                    )
                    .clickable { onSelect(mode) }
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    mode.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    color = if (active) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

private data class FunctionStatus(val text: String, val active: Boolean, val known: Boolean)

/** 四宫格卡片的副标题：有真实/本地状态时显示状态，否则显示功能说明。 */
private fun functionStatus(function: VehicleFunction, state: HomeUiState): FunctionStatus {
    val overview = state.overview
    return when (function) {
        VehicleFunction.AIR -> when (overview?.airOn) {
            true -> FunctionStatus(
                overview.airTargetTemp?.let { "已开启 · ${round(it)}℃" } ?: "已开启",
                true,
                true
            )

            false -> FunctionStatus("已关闭", false, true)
            null -> FunctionStatus(function.subtitle, false, false)
        }

        VehicleFunction.SEAT -> {
            val heat = overview?.seatHeatLevel
            val airy = overview?.seatAiryLevel
            when {
                (airy ?: 0) > 0 -> FunctionStatus("通风 · $airy 档", true, true)
                (heat ?: 0) > 0 -> FunctionStatus("加热 · $heat 档", true, true)
                heat != null || airy != null -> FunctionStatus("已关闭", false, true)
                else -> FunctionStatus(function.subtitle, false, false)
            }
        }

        VehicleFunction.SUNROOF -> when (overview?.sunroofOpen) {
            true -> FunctionStatus("已打开", true, true)
            false -> FunctionStatus("已关闭", false, true)
            null -> FunctionStatus(function.subtitle, false, false)
        }

        VehicleFunction.SENTINEL -> when (overview?.sentinelOn) {
            true -> FunctionStatus("看守中", true, true)
            false -> FunctionStatus("已关闭", false, true)
            null -> FunctionStatus(function.subtitle, false, false)
        }
    }
}

@Composable
private fun VehicleFunctions(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    Text("车辆功能", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        VehicleFunction.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { function ->
                    val status = functionStatus(function, state)
                    FeatureCard(
                        name = function.title,
                        desc = status.text,
                        icon = function.icon,
                        tint = MaterialTheme.colorScheme.primary,
                        highlighted = status.active,
                        enabled = !state.functionBusy,
                        modifier = Modifier.weight(1f),
                        onClick = { onEvent(HomeEvent.FunctionClicked(function)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureCard(
    name: String,
    desc: String,
    icon: String,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = AppTheme.palette.cardBg),
        border = BorderStroke(1.dp, AppTheme.palette.line),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (highlighted) tint.copy(alpha = 0.14f) else AppTheme.palette.tagBg
                    ),
                contentAlignment = Alignment.Center
            ) {
                LineIcon(icon, tint, Modifier.size(21.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (highlighted) tint else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

private data class QuickEntry(
    val name: String,
    val icon: String,
    val action: ControlAction?,
    val confirmHint: String = "",
    val tint: Color? = null,
    val event: HomeEvent? = null
)

/** 空调 / 座椅的参数弹层：从底部弹出，带当前状态与目标值，确认后才下发指令。 */
@Composable
private fun FunctionSheet(
    function: VehicleFunction,
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit
) {
    val busy = state.functionBusy
    Dialog(
        onDismissRequest = { if (!busy) onEvent(HomeEvent.DismissFunction) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = AppTheme.palette.cardBg,
                tonalElevation = 0.dp
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 10.dp, bottom = 14.dp)
                ) {
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(AppTheme.palette.line)
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            function.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        // 座椅状态未知时，标签跟随当前编辑的模式，避免选着通风却显示“座椅加热”。
                        val status = functionStatus(function, state).let { base ->
                            if (function == VehicleFunction.SEAT && !base.known) {
                                FunctionStatus("座椅${state.seatDraftMode.label}", false, false)
                            } else {
                                base
                            }
                        }
                        StatusPill(status.text, status.active, status.known)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        state.displayName.takeIf { it != "未选择车辆" } ?: "当前车辆",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(Modifier.height(18.dp))
                    if (function == VehicleFunction.AIR) {
                        AirSheetBody(state, onEvent)
                    } else {
                        SeatSheetBody(state, onEvent)
                    }

                    Spacer(Modifier.height(22.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onEvent(HomeEvent.DismissFunction) },
                            enabled = !busy,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, AppTheme.palette.line),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = AppTheme.palette.cardBg,
                                contentColor = AppTheme.palette.title
                            )
                        ) { Text("取消") }

                        Button(
                            onClick = { onEvent(airOrSeatSubmit(function, state)) },
                            enabled = !busy,
                            modifier = Modifier
                                .weight(1.4f)
                                .height(50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(submitLabel(function, state))
                        }
                    }

                    // 已在运行且改了温度时，主按钮是“设为 xx℃”，这里保留一个直接关闭的出口。
                    if (function == VehicleFunction.AIR && airIntent(state) == AirIntent.UPDATE) {
                        TextButton(
                            onClick = {
                                onEvent(
                                    HomeEvent.AirRequested(
                                        on = false,
                                        temperature = state.airDraftTemp
                                    )
                                )
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "不调温度，直接关闭空调",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

/**
 * 空调主操作：
 * - 未开启 → 开启并设定温度
 * - 已开启且温度未变 → 关闭
 * - 已开启且改了温度 → 按新温度重新下发（车端即更新设定温度，不能只调本地）
 */
private enum class AirIntent { TURN_ON, UPDATE, TURN_OFF }

private fun airIntent(state: HomeUiState): AirIntent {
    if (state.overview?.airOn != true) return AirIntent.TURN_ON
    val running = state.overview?.airTargetTemp?.toInt() ?: VehicleRepository.DEFAULT_AIR_TEMP
    return if (state.airDraftTemp == running) AirIntent.TURN_OFF else AirIntent.UPDATE
}

private fun airOrSeatSubmit(function: VehicleFunction, state: HomeUiState): HomeEvent =
    if (function == VehicleFunction.AIR) {
        HomeEvent.AirRequested(
            on = airIntent(state) != AirIntent.TURN_OFF,
            temperature = state.airDraftTemp
        )
    } else {
        HomeEvent.SeatRequested(mode = state.seatDraftMode, level = state.seatDraftLevel)
    }

private fun submitLabel(function: VehicleFunction, state: HomeUiState): String = when (function) {
    VehicleFunction.AIR -> when (airIntent(state)) {
        AirIntent.TURN_ON -> "开启空调"
        AirIntent.UPDATE -> "设为 ${state.airDraftTemp}℃"
        AirIntent.TURN_OFF -> "关闭空调"
    }

    else -> {
        val mode = state.seatDraftMode
        val running = if (mode == SeatMode.HEAT) state.overview?.seatHeatLevel
        else state.overview?.seatAiryLevel
        when {
            state.seatDraftLevel == 0 -> "关闭座椅${mode.label}"
            // 已经在加热 / 通风时，按钮语义是“改档位”，不是重新打开。
            (running ?: 0) in 1..3 -> "更新为 ${state.seatDraftLevel} 档"
            else -> "开启 ${state.seatDraftLevel} 档"
        }
    }
}

@Composable
private fun AirSheetBody(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val temp = state.airDraftTemp
    val intent = airIntent(state)
    val running = state.overview?.airTargetTemp?.toInt()
    val hint = when (intent) {
        AirIntent.TURN_ON -> "将空调设为以下温度并开启，运行 5 分钟"
        AirIntent.UPDATE -> "空调正在运行，确认后按 ${temp}℃ 重新下发，运行时长重新计 5 分钟"
        AirIntent.TURN_OFF -> "空调正在运行（${running ?: VehicleRepository.DEFAULT_AIR_TEMP}℃），调整温度可更新设定，或直接关闭"
    }
    Text(
        hint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(14.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = AppTheme.palette.tagBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepButton("−", enabled = temp > 16) { onEvent(HomeEvent.AirTempChanged(temp - 1)) }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("$temp℃", fontSize = 32.sp, fontWeight = FontWeight.Medium)
                Text(
                    "设定温度 · 16–32℃",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StepButton("+", enabled = temp < 32) { onEvent(HomeEvent.AirTempChanged(temp + 1)) }
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(18, 22, 25, 28).forEach { preset ->
            val selected = preset == temp
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                    .clickable { onEvent(HomeEvent.AirTempChanged(preset)) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${preset}℃",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SeatSheetBody(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val mode = state.seatDraftMode
    Text(
        "主驾座椅${mode.label}，持续 15 分钟后自动关闭；加热与通风互斥，开一侧会关另一侧",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(14.dp))
    // 加热 / 通风切换：两段式，选中态用主色的浅底 + 主色字，避免和下面的档位按钮抢视觉。
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SeatMode.entries.forEach { item ->
            val selected = item == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                    .clickable { onEvent(HomeEvent.SeatModeChanged(item)) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    item.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 1, 2, 3).forEach { level ->
            val selected = level == state.seatDraftLevel
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                    .clickable { onEvent(HomeEvent.SeatLevelChanged(level)) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (level == 0) "关闭" else "$level 档",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StepButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val tint = if (enabled) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.10f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 20.sp, color = tint, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun StatusPill(text: String, active: Boolean, known: Boolean) {
    val container = when {
        !known -> MaterialTheme.colorScheme.surfaceContainerHigh
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val content = when {
        !known -> MaterialTheme.colorScheme.onSurfaceVariant
        active -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = content)
    }
}

private fun formatLocationCoords(lat: Double, lon: Double): String =
    String.format(Locale.ROOT, "经度 %.5f · 纬度 %.5f", lon, lat)

@Composable
private fun VehicleLocationDialog(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val palette = AppTheme.palette
    val overview = state.overview
    val lat = overview?.latitude
    val lon = overview?.longitude
    val hasPoint = lat != null && lon != null
    var mapFailed by remember(hasPoint, lat, lon) { mutableStateOf(false) }
    Dialog(
        onDismissRequest = { onEvent(HomeEvent.DismissVehicleLocation) },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        DialogSystemBars()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.pageBg)
        ) {
            if (hasPoint && !mapFailed) {
                VehicleLocationMap(
                    lat = lat!!,
                    lon = lon!!,
                    accentColor = palette.accentText.toArgb(),
                    modifier = Modifier.fillMaxSize(),
                    onFailed = { mapFailed = true }
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(palette.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.locationBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp,
                                color = palette.accentText
                            )
                        } else {
                            LineIcon("location", palette.accentText, Modifier.size(28.dp))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        when {
                            hasPoint -> "地图加载失败，已显示定位信息"
                            state.locationBusy -> "正在更新车辆位置…"
                            else -> "暂无车辆定位"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.title,
                        textAlign = TextAlign.Center
                    )
                    if (hasPoint) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            formatLocationCoords(lat!!, lon!!),
                            fontSize = 12.sp,
                            color = palette.sub
                        )
                    } else if (!state.locationBusy) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "点击右下角按钮刷新定位",
                            fontSize = 12.sp,
                            color = palette.sub,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // 返回按钮悬浮在地图上方（页面不显示标题）
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 12.dp, top = 12.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.cardBg)
                    .border(1.dp, palette.line, CircleShape)
                    .clickable { onEvent(HomeEvent.DismissVehicleLocation) },
                contentAlignment = Alignment.Center
            ) {
                LineIcon("back", palette.title, Modifier.size(20.dp))
            }

            if (hasPoint) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, bottom = 16.dp, end = 72.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.cardBg.copy(alpha = 0.94f))
                            .border(1.dp, palette.line, RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LineIcon("location", palette.accentText, Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Column {
                                Text(
                                    state.vehicleAddress ?: "车辆当前位置",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.title,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    formatLocationCoords(lat!!, lon!!),
                                    fontSize = 11.sp,
                                    color = palette.sub
                                )
                            }
                        }
                    }
                }
            }

            if (state.locationError != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 16.dp, top = 64.dp, end = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.errorBg)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(
                        state.locationError,
                        fontSize = 11.sp,
                        color = palette.errorFg,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.cardBg)
                    .border(1.dp, palette.line, CircleShape)
                    .clickable(enabled = !state.locationBusy) {
                        onEvent(HomeEvent.RefreshVehicleLocation)
                    },
                contentAlignment = Alignment.Center
            ) {
                if (state.locationBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = palette.accentText
                    )
                } else {
                    LineIcon("refresh", palette.accentText, Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun QuickControls(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "快捷控制",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = { onEvent(HomeEvent.Refresh) }) {
            Text(
                "刷新",
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    val locked = state.homeData?.overview?.doorLocked
    val lockAction = when (locked) {
        false -> ControlAction.LOCK
        true -> ControlAction.UNLOCK
        null -> null
    }
    val lockLabel = when (locked) {
        true -> "已锁车"
        false -> "已解锁"
        null -> "车锁"
    }
    val lockTint = when (locked) {
        true -> HomeSuccess
        false -> HomeDanger
        null -> null
    }
    val windowsClosed = state.homeData?.overview?.windowsClosed
    val windowLabel = when (windowsClosed) {
        true -> "已关窗"
        false -> "已开窗"
        null -> "车窗"
    }
    // 已关窗时点击开窗、已开窗时点击关窗；状态未知时默认关窗，避免误开。
    val windowAction = when (windowsClosed) {
        true -> ControlAction.WINDOW_OPEN
        else -> ControlAction.WINDOW_CLOSE
    }
    val windowTint = when (windowsClosed) {
        true -> HomeSuccess
        false -> HomeDanger
        null -> null
    }
    val tailgateClosed = state.homeData?.overview?.tailgateClosed
    val tailgateLabel = when (tailgateClosed) {
        true -> "尾门已关"
        false -> "尾门已开"
        null -> "尾门"
    }
    val tailgateAction =
        if (tailgateClosed == false) ControlAction.TAILGATE_CLOSE else ControlAction.TAILGATE_OPEN
    val tailgateTint = when (tailgateClosed) {
        true -> HomeSuccess
        false -> HomeDanger
        null -> null
    }
    val entries = listOf(
        QuickEntry(lockLabel, "lock", lockAction, "lock", lockTint),
        QuickEntry("闪灯鸣笛", "horn", ControlAction.FLASH_HORN),
        QuickEntry(windowLabel, "window", windowAction, "window", windowTint),
        QuickEntry(tailgateLabel, "tailgate", tailgateAction, "tailgate", tailgateTint),
        QuickEntry("前除霜", "defrost", ControlAction.FRONT_DEFROST),
        QuickEntry("预约出行", "schedule", null, event = HomeEvent.OpenTravelReservation),
        QuickEntry("车辆位置", "location", null, event = HomeEvent.OpenVehicleLocation)
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = AppTheme.palette.cardBg),
        border = BorderStroke(1.dp, AppTheme.palette.line),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            entries.chunked(4).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    row.forEach { entry ->
                        QuickButton(entry, onEvent, Modifier.weight(1f))
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun QuickButton(
    entry: QuickEntry,
    onEvent: (HomeEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AppTheme.palette
    val tint = entry.tint ?: palette.accentText
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                entry.event?.let(onEvent) ?: entry.action?.let {
                    onEvent(
                        HomeEvent.ControlRequested(
                            it
                        )
                    )
                }
            }
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            LineIcon(entry.icon, tint, Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            entry.name,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = palette.title
        )
    }
}

private data class TyreSummary(val label: String, val detail: String, val abnormal: Boolean)

private fun isTyreAbnormal(tyre: TyreInfo): Boolean {
    val pressure = tyre.pressureBar
    return tyre.warning == true || (pressure != null && (pressure < 1.8 || pressure > 3.2))
}

private fun tyreSummary(tyres: List<TyreInfo>): TyreSummary {
    if (tyres.isEmpty()) return TyreSummary("暂无数据", "点击查看胎压详情", false)
    val abnormal = tyres.filter(::isTyreAbnormal)
    if (abnormal.isNotEmpty()) {
        val detail = abnormal.joinToString("、") { tyre ->
            "${tyre.label} ${tyre.pressureBar?.let { "${round(it)} bar" } ?: "无数据"}"
        }
        return TyreSummary("胎压异常", detail, true)
    }
    val missing = tyres.filter { it.pressureBar == null }
    if (missing.isNotEmpty()) {
        return TyreSummary("部分未知", "${missing.joinToString("、") { it.label }}暂无数据", false)
    }
    val values = tyres.mapNotNull { it.pressureBar }
    return TyreSummary("全部正常", "四轮 ${round(values.min())}–${round(values.max())} bar", false)
}

@Composable
private fun TravelReservationSheet(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val draft = state.travelDraft
    val busy = state.travelBusy
    val editing = state.travelEditingIndex
    val draftPlans = state.travelPlans
    val travelError = state.travelError
    val update: (TravelReservation) -> Unit = { onEvent(HomeEvent.TravelDraftChanged(it)) }
    val sectionColor = MaterialTheme.colorScheme.surfaceContainerLow
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)

    Dialog(
        onDismissRequest = { if (!busy) onEvent(HomeEvent.DismissTravelReservation) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                Column(Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(top = 10.dp)
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        )
                        Spacer(Modifier.height(14.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "预约出行",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    state.displayName.takeIf { it != "未选择车辆" } ?: "当前车辆",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                    .clickable(enabled = !busy) { onEvent(HomeEvent.NewTravelReservation) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    "新建预约",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "预约列表",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                if (draftPlans.isEmpty()) "暂无预约" else "${draftPlans.size} 条",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        if (draftPlans.isEmpty()) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(sectionColor)
                                    .padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "保存预约后会显示在这里",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                draftPlans.forEachIndexed { index, plan ->
                                    TravelPlanCard(
                                        plan = plan,
                                        editing = editing == index,
                                        enabled = !busy,
                                        onClick = { onEvent(HomeEvent.EditTravelPlan(index)) },
                                        onDelete = { onEvent(HomeEvent.DeleteTravelPlan(index)) }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "出发时间",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            if (editing != null) {
                                Text(
                                    "编辑预约",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = sectionColor)
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TimeStepper(
                                        "时",
                                        draft.hour,
                                        Modifier.weight(1f),
                                        enabled = !busy
                                    ) { delta ->
                                        update(draft.copy(hour = ((draft.hour + delta) % 24 + 24) % 24))
                                    }
                                    Text(
                                        ":",
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    TimeStepper(
                                        "分",
                                        draft.minute,
                                        Modifier.weight(1f),
                                        enabled = !busy
                                    ) { delta ->
                                        update(draft.copy(minute = ((draft.minute + delta * 5) % 60 + 60) % 60))
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Box(Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(lineColor))
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "重复日期",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        draft.cycleLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    (1..7).forEach { day ->
                                        val selected = day in draft.cycle
                                        ChoiceChip(
                                            TravelReservation.WEEKDAY_LABELS[day - 1],
                                            selected = selected,
                                            enabled = !busy,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            if (selected && draft.cycle.size <= 1) return@ChoiceChip
                                            val next =
                                                if (selected) draft.cycle - day else draft.cycle + day
                                            update(draft.copy(cycle = next.sorted()))
                                        }
                                    }
                                }
                                Text(
                                    "至少选择一天，全部选择表示每天",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        Text(
                            "舒适功能",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = sectionColor)
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "空调",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            if (draft.airOn) "到点自动开启并调至设定温度" else "预约时不开启空调",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = draft.airOn,
                                        onCheckedChange = { update(draft.copy(airOn = it)) },
                                        enabled = !busy
                                    )
                                }
                                if (draft.airOn) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        StepButton("−", enabled = !busy && draft.temperature > 16) {
                                            update(draft.copy(temperature = draft.temperature - 1))
                                        }
                                        Column(
                                            Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                "${draft.temperature}℃",
                                                fontSize = 24.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                "设定温度 · 16–32℃",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        StepButton("+", enabled = !busy && draft.temperature < 32) {
                                            update(draft.copy(temperature = draft.temperature + 1))
                                        }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Box(Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(lineColor))
                                Spacer(Modifier.height(12.dp))

                                Text(
                                    "主驾座椅",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ChoiceChip(
                                        "关闭",
                                        selected = draft.seatLevel == 0,
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f)
                                    ) { update(draft.copy(seatLevel = 0)) }
                                    ChoiceChip(
                                        "加热",
                                        selected = draft.seatLevel > 0 && draft.seatMode == SeatMode.HEAT,
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        val level =
                                            if (draft.seatLevel > 0 && draft.seatMode == SeatMode.HEAT) draft.seatLevel else 2
                                        update(
                                            draft.copy(
                                                seatMode = SeatMode.HEAT,
                                                seatLevel = level
                                            )
                                        )
                                    }
                                    ChoiceChip(
                                        "通风",
                                        selected = draft.seatLevel > 0 && draft.seatMode == SeatMode.AIRY,
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        val level =
                                            if (draft.seatLevel > 0 && draft.seatMode == SeatMode.AIRY) draft.seatLevel else 2
                                        update(
                                            draft.copy(
                                                seatMode = SeatMode.AIRY,
                                                seatLevel = level
                                            )
                                        )
                                    }
                                }
                                if (draft.seatLevel > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        (1..3).forEach { level ->
                                            ChoiceChip(
                                                "$level 档",
                                                selected = draft.seatLevel == level,
                                                enabled = !busy,
                                                modifier = Modifier.weight(1f)
                                            ) { update(draft.copy(seatLevel = level)) }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Box(Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(lineColor))
                                Spacer(Modifier.height(12.dp))

                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "前除霜",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            "到点开启前挡风玻璃除霜",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = draft.frontDefrost,
                                        onCheckedChange = { update(draft.copy(frontDefrost = it)) },
                                        enabled = !busy
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Surface(shape = RoundedCornerShape(14.dp), color = sectionColor) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    if (editing != null) "更新后" else "将保存",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    draft.summary(),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                    }
                    if (travelError != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                travelError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(top = 10.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onEvent(HomeEvent.DismissTravelReservation) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) { Text("取消") }
                        Button(
                            onClick = { onEvent(HomeEvent.SubmitTravelReservation) },
                            enabled = !busy,
                            modifier = Modifier.weight(1.5f),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (editing != null) "更新预约" else "保存预约")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TravelPlanCard(
    plan: TravelReservation,
    editing: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (editing) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (editing) BorderStroke(1.dp, accent) else null
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(enabled = enabled, onClick = onClick)
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    plan.timeLabel,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (editing) accent else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    plan.cycleLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (editing) accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .width(1.dp)
                    .height(32.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            )
            Spacer(Modifier.width(12.dp))
            Text(
                plan.featuresLabel,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = enabled, onClick = onDelete)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    "删除",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TimeStepper(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean,
    onDelta: (Int) -> Unit
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            StepButton("−", enabled = enabled) { onDelta(-1) }
            Text(
                "%02d".format(value),
                fontSize = 30.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            StepButton("+", enabled = enabled) { onDelta(1) }
        }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val background = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (selected) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = content
        )
    }
}

@Composable
private fun TyrePressureCard(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val tyres: List<TyreInfo> = state.homeData?.tyres.orEmpty()
    val summary = tyreSummary(tyres)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable { onEvent(HomeEvent.OpenTyreDetails) },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = AppTheme.palette.cardBg),
        border = BorderStroke(1.dp, AppTheme.palette.line),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "胎压监测",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    summary.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(8.dp))
            TyreStatusPill(summary.label, summary.abnormal)
            Spacer(Modifier.width(6.dp))
            LineIcon(
                "chevron_right",
                MaterialTheme.colorScheme.onSurfaceVariant,
                Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun TyreStatusPill(label: String, abnormal: Boolean) {
    val container =
        if (abnormal) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val content =
        if (abnormal) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(container)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = content)
    }
}

/** 消息中心：最近的车控操作记录，按日期分组；数据落在本地，杀掉进程也不会丢。 */
@Composable
private fun CommandLogScreen(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val logs = state.commandLog
    Scaffold(
        containerColor = AppTheme.palette.pageBg,
        topBar = {
            // 同胎压详情页：自定义 topBar 不消费系统栏 inset，显式补状态栏高度并让标题居中。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    TextButton(onClick = { onEvent(HomeEvent.CloseCommandLog) }) {
                        LineIcon("back", MaterialTheme.colorScheme.primary, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("返回")
                    }
                }
                Text(
                    "消息中心",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(2f)
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (logs.isNotEmpty()) {
                        TextButton(onClick = { onEvent(HomeEvent.ClearCommandLog) }) { Text("清空") }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (logs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LineIcon(
                        "bell",
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "暂无操作记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "首页下发的车控指令会记在这里",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            logs.groupBy { logDayLabel(it.at) }.forEach { (day, entries) ->
                Text(
                    day,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    entries.forEach { entry -> CommandLogRow(entry) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CommandLogRow(entry: CommandLogEntry) {
    val tint = when {
        entry.succeeded -> HomeSuccess
        entry.status == "failed" -> HomeDanger
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = AppTheme.palette.cardBg),
        border = BorderStroke(1.dp, AppTheme.palette.line),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.action,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (entry.detail.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        entry.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    logTimeLabel(entry.at),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(tint.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        entry.statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = tint
                    )
                }
            }
        }
    }
}

private fun logTimeLabel(at: Long): String =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm"))

/** 消息中心分组标题：今天 / 昨天 / 具体日期。 */
private fun logDayLabel(at: Long): String {
    val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        else -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
    }
}

@Composable
private fun TyreDetailsScreen(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val tyres: List<TyreInfo> = state.homeData?.tyres.orEmpty()
    val summary = tyreSummary(tyres)
    Scaffold(
        containerColor = AppTheme.palette.pageBg,
        topBar = {
            // 自定义 topBar 不消费系统栏 inset，这里显式补状态栏高度，左右各占一份让标题严格居中。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    TextButton(onClick = { onEvent(HomeEvent.CloseTyreDetails) }) {
                        LineIcon("back", MaterialTheme.colorScheme.primary, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("返回")
                    }
                }
                Text(
                    "胎压详情",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(2f)
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    TextButton(onClick = { onEvent(HomeEvent.Refresh) }) { Text("刷新") }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = AppTheme.palette.cardBg),
                border = BorderStroke(1.dp, AppTheme.palette.line),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "当前状态",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            summary.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TyreStatusPill(summary.label, summary.abnormal)
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                "四轮读数",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(12.dp))

            tyres.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { tyre -> TyreDetailCard(tyre, Modifier.weight(1f)) }
                    repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (state.isLoading) {
                Spacer(Modifier.height(8.dp))
                LinearProgress()
            }
            state.error?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun TyreDetailCard(tyre: TyreInfo, modifier: Modifier = Modifier) {
    val abnormal = isTyreAbnormal(tyre)
    val valueColor =
        if (abnormal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = AppTheme.palette.cardBg),
        border = BorderStroke(1.dp, AppTheme.palette.line),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tyre.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.weight(1f))
                if (abnormal) TyreStatusPill("异常", true)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                tyre.pressureBar?.let { "${round(it)} bar" } ?: "--",
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = valueColor
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (tyre.pressureBar == null) "暂无读数" else "参考范围 2.2–2.8 bar",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// 首页状态色（成功 / 警示）随系统深浅模式切换，避免深色模式下深绿深红对比度不足。
private val HomeSuccess: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.success

private val HomeDanger: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.danger

// 「我的」页配色随系统深浅模式切换，统一取自 AppTheme.palette。
private val MinePageBg: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.pageBg

private val MineCardBg: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.cardBg

/** 主色实底：渐变卡片、高亮标签等白字压在上面的场景。 */
private val MineAccent: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.accent

/** 主色文字/图标：铺在页面或卡片上时使用，深色模式下更亮。 */
private val MineAccentText: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.accentText

private val MineAccentSoft: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.accentSoft

private val MineTitle: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.title

private val MineSub: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.sub

private val MineGradientStart: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.gradientStart

private val MineGradientEnd: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.gradientEnd

private val MineTagBg: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.tagBg

private val MineDangerBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.dangerBorder

private val MineDangerText: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.dangerText

/** 我的页：账号卡片 + 桌面小组件入口 + 退出登录。 */
@Composable
private fun MineScreen(
    session: AuthSession,
    vin: String,
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
    onLogout: () -> Unit,
    onOpenWidgets: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var avatar by remember { mutableStateOf(loadAvatarBitmap(context)) }
    val pickAvatar =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { saveAvatar(context, uri) }
                    if (saved) {
                        avatar = withContext(Dispatchers.IO) { loadAvatarBitmap(context) }
                        Toast.makeText(context, "头像已更新", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "头像设置失败，请重试", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    val palette = AppTheme.palette
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MinePageBg)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(230.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(palette.accentSoft, palette.pageBg.copy(alpha = 0f))
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            Spacer(Modifier.height(16.dp))
            Text("我的", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MineTitle)
            Spacer(Modifier.height(2.dp))
//        Text("账号与桌面小组件", fontSize = 12.sp, color = MineSub)
            Spacer(Modifier.height(16.dp))

            // 账号信息卡片：白底圆角卡 + 渐变头像，延续登录页的视觉语言。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.cardBg)
                    .border(1.dp, palette.line, RoundedCornerShape(24.dp))
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(palette.gradientStart, palette.gradientEnd)
                                )
                            )
                            .clickable { pickAvatar.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        val avatarBitmap = avatar
                        if (avatarBitmap != null) {
                            Image(
                                bitmap = avatarBitmap,
                                contentDescription = "头像",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            LineIcon("user", Color.White, Modifier.size(26.dp))
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(3.dp)
                                .size(19.dp)
                                .clip(CircleShape)
                                .background(palette.cardBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(17.dp)
                                    .clip(CircleShape)
                                    .background(palette.accentSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                LineIcon("camera", palette.accentText, Modifier.size(10.dp))
                            }
                        }
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            maskPhone(session.phone),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(5.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.accentSoft)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                if (session.loginMode == LoginMode.PASSWORD) "密码登录" else "验证码登录",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.accentText
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.line)
                )
                Spacer(Modifier.height(13.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("设备 ID", fontSize = 10.sp, color = palette.sub)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            session.deviceId.take(12) + if (session.deviceId.length > 12) "…" else "",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        Modifier
                            .padding(horizontal = 12.dp)
                            .width(1.dp)
                            .height(30.dp)
                            .background(palette.line)
                    )
                    Column(Modifier.weight(1.1f)) {
                        Text("会话续期", fontSize = 10.sp, color = palette.sub)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (session.canRenew) "已开启 · 到期自动续期" else "未开启 · 到期需重新登录",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) { }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.cardBg)
                    .border(1.dp, palette.line, RoundedCornerShape(24.dp))
                    .clickable(enabled = vin.isNotBlank()) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as? android.content.ClipboardManager
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("VIN", vin)
                        )
                        Toast.makeText(context, "VIN 已复制", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(MineAccentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    LineIcon("car", MineAccentText, Modifier.size(21.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("车架号（VIN）", fontSize = 11.sp, color = MineSub)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        vin.ifBlank { "暂无车辆" },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MineTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (vin.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(MineAccentSoft)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            "复制",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MineAccentText
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val tripEnabled = state.tripRecordEnabled
            val tripCanToggle =
                tripEnabled != null && !state.tripRecordBusy && !state.tripRecordLoading
            val tripCanRetry = !tripCanToggle && !state.tripRecordLoading &&
                    (state.tripRecordError != null || tripEnabled == null)
            val tripSubtitle = when {
                state.tripRecordLoading && tripEnabled == null -> "正在读取开关状态…"
                state.tripRecordBusy ->
                    if (tripEnabled == true) "正在关闭行程记录…" else "正在开启行程记录…"

                state.tripRecordError != null && tripEnabled == null ->
                    "${state.tripRecordError}，点击重试"

                state.tripRecordError != null -> state.tripRecordError
                tripEnabled == true -> "已开启 · 自动记录车辆当前行程"
                tripEnabled == false -> "已关闭 · 不再记录新的行程"
                else -> "点击读取当前开关状态"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.cardBg)
                    .border(1.dp, palette.line, RoundedCornerShape(24.dp))
                    .clickable(enabled = tripCanToggle || tripCanRetry) {
                        if (tripCanToggle) {
                            onEvent(HomeEvent.ToggleTripRecord(tripEnabled != true))
                        } else {
                            onEvent(HomeEvent.LoadTripRecordState)
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(MineAccentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    LineIcon("route", MineAccentText, Modifier.size(21.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "行程控制",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MineTitle
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tripSubtitle,
                        fontSize = 11.sp,
                        color = if (state.tripRecordError != null) MineDangerText else MineSub,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                if (state.tripRecordBusy || (state.tripRecordLoading && tripEnabled == null)) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MineAccentText,
                        strokeWidth = 2.dp
                    )
                } else {
                    Switch(
                        checked = tripEnabled == true,
                        onCheckedChange = null,
                        enabled = tripEnabled != null && !state.tripRecordLoading
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.cardBg)
                    .border(1.dp, palette.line, RoundedCornerShape(24.dp))
            ) {
                MineMenuRow(
                    icon = "widget",
                    title = "增加小组件",
                    subtitle = "车况 · 状态条 · 快捷动作 添加到桌面",
                    tag = "5 种",
                    onClick = onOpenWidgets
                )
            }

            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                onClick = onLogout,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MineDangerBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MineCardBg,
                    contentColor = MineDangerText
                )
            ) {
                Text("退出登录", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}


private const val AVATAR_FILE_NAME = "mine_avatar.jpg"

/** 从本地相册选取的图片裁剪为方形头像并保存到应用私有目录。 */
private fun saveAvatar(context: Context, uri: Uri): Boolean = runCatching {
    val resolver = context.contentResolver
    val source = ImageDecoder.createSource(resolver, uri)
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val maxDim = maxOf(info.size.width, info.size.height)
        if (maxDim > 1024) {
            val scale = 1024f / maxDim
            decoder.setTargetSize(
                (info.size.width * scale).toInt().coerceAtLeast(1),
                (info.size.height * scale).toInt().coerceAtLeast(1)
            )
        }
    }
    val side = minOf(bitmap.width, bitmap.height)
    val left = (bitmap.width - side) / 2
    val top = (bitmap.height - side) / 2
    val square = Bitmap.createBitmap(bitmap, left, top, side, side)
    val scaled = if (square.width > 384) {
        Bitmap.createScaledBitmap(square, 384, 384, true)
    } else {
        square
    }
    val file = java.io.File(context.filesDir, AVATAR_FILE_NAME)
    val ok = java.io.FileOutputStream(file).use { out ->
        scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
    }
    if (bitmap !== square) bitmap.recycle()
    if (square !== scaled) square.recycle()
    scaled.recycle()
    ok
}.getOrDefault(false)

private fun loadAvatarBitmap(context: Context): ImageBitmap? {
    val file = java.io.File(context.filesDir, AVATAR_FILE_NAME)
    if (!file.exists()) return null
    return runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
}

@Composable
private fun MineMenuRow(
    icon: String,
    title: String,
    subtitle: String,
    tag: String? = null,
    highlightTag: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(MineAccentSoft),
            contentAlignment = Alignment.Center
        ) {
            LineIcon(icon, MineAccentText, Modifier.size(21.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MineTitle)
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                fontSize = 11.sp,
                color = MineSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (tag != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (highlightTag) MineAccent else MineTagBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    tag,
                    fontSize = 10.sp,
                    fontWeight = if (highlightTag) FontWeight.Bold else FontWeight.Normal,
                    color = if (highlightTag) Color.White else MineSub
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        LineIcon("chevron_right", MineSub, Modifier.size(18.dp))
    }
}

private fun round(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else String.format("%.1f", value)

private fun maskPhone(phone: String): String =
    if (phone.length >= 7) "${phone.take(3)}****${phone.takeLast(4)}" else phone
