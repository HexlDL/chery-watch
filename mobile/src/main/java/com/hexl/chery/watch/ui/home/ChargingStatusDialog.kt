package com.hexl.chery.watch.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hexl.chery.watch.ui.theme.AppTheme
import com.hexl.chery.watch.ui.theme.DialogSystemBars
import java.util.Locale
import kotlin.math.round

/**
 * 充电状态页面：仅在车辆充电中时从首页「车辆状态」卡片点入。
 * 所有数据均来自实时车况，缺失字段显示 --，不推算未校验的状态码。
 */
@Composable
internal fun ChargingStatusDialog(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val palette = AppTheme.palette
    val overview = state.overview
    val charging = overview?.charging == true
    val gunConnected = overview?.chargingGunConnected
    val statusText = when {
        charging -> "充电中"
        gunConnected == true -> "已插枪"
        else -> "未充电"
    }
    val statusColor = if (charging) palette.success else palette.accentText
    val statusBg = if (charging) palette.success.copy(alpha = 0.14f) else palette.accentSoft
    val percent = overview?.energyPercent?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
    val remainingMinutes = if (charging) overview?.chargingRemainingMinutes else null
    val powerKw = overview?.chargingPowerKw?.takeIf { it > 0.0 }
    val voltage = overview?.chargingVoltageV?.takeIf { it > 0.0 }
    val current = overview?.chargingCurrentA?.takeIf { it >= 0.0 && it.isFinite() }

    Dialog(
        onDismissRequest = { onEvent(HomeEvent.DismissChargingDetails) },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        DialogSystemBars()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.pageBg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onEvent(HomeEvent.DismissChargingDetails) }
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LineIcon("back", palette.title, Modifier.size(20.dp))
                    }
                }
                Text(
                    "充电状态",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.title,
                    maxLines = 1
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(palette.cardBg)
                            .border(1.dp, palette.line, CircleShape)
                            .clickable(enabled = !state.chargingRefreshing) {
                                onEvent(HomeEvent.RefreshChargingStatus)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.chargingRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = palette.accentText
                            )
                        } else {
                            LineIcon("refresh", palette.accentText, Modifier.size(18.dp))
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.cardBg)
                        .border(1.dp, palette.line, RoundedCornerShape(24.dp))
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(164.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val strokeWidth = 12.dp.toPx()
                            val inset = strokeWidth / 2f
                            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                            drawArc(
                                color = palette.thumbBg,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                            val sweep = 360f * ((percent ?: 0.0) / 100.0).toFloat()
                            if (sweep > 0f) {
                                drawArc(
                                    color = statusColor,
                                    startAngle = -90f,
                                    sweepAngle = sweep.coerceAtMost(359.5f),
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(statusBg),
                                contentAlignment = Alignment.Center
                            ) {
                                LineIcon("bolt", statusColor, Modifier.size(19.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    percent?.let { round(it).toLong().toString() } ?: "--",
                                    fontSize = 30.sp,
                                    lineHeight = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.title
                                )
                                if (percent != null) {
                                    Text(
                                        "%",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.title,
                                        modifier = Modifier.padding(start = 1.dp, bottom = 4.dp)
                                    )
                                }
                            }
                            Text(
                                statusText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = statusColor,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }

                    val remainingLabel = formatChargingRemainingMinutes(remainingMinutes)
                    if (remainingLabel != null) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(statusBg)
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                "预计还需 $remainingLabel",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = statusColor
                            )
                        }
                    } else if (charging) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "剩余充电时间计算中",
                            fontSize = 12.sp,
                            color = palette.sub
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ChargeMetric(
                        label = "充电功率",
                        value = powerKw?.let { "${formatOneDecimal(it)} kW" } ?: "--",
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ChargeMetric(
                        label = "电压",
                        value = voltage?.let { "${formatOneDecimal(it)} V" } ?: "--",
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ChargeMetric(
                        label = "电流",
                        value = current?.let { "${formatOneDecimal(it)} A" } ?: "--",
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }

                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.cardBg)
                        .border(1.dp, palette.line, RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                ) {
                    ChargeDetailRow(
                        label = "当前电量",
                        value = percent?.let { "${round(it).toLong()}%" } ?: "--"
                    )
                    ChargeDivider()
                    ChargeDetailRow(
                        label = "当前续航",
                        value = state.selectedRangeKm?.let { "${round(it).toLong()} km" } ?: "--"
                    )
                    ChargeDivider()
                    ChargeDetailRow(
                        label = "充电方式",
                        value = chargingModeLabel(powerKw)
                    )
                    ChargeDivider()
                    ChargeDetailRow(
                        label = "充电枪",
                        value = when (gunConnected) {
                            true -> "已连接"
                            false -> "未连接"
                            null -> "--"
                        },
                        valueColor = if (gunConnected == true) statusColor else palette.title
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    "数据更新于 ${overview?.updatedAt ?: "--"} · 点击右上角刷新",
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 11.sp,
                    color = palette.sub,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun ChargeMetric(label: String, value: String, modifier: Modifier = Modifier) {
    val palette = AppTheme.palette
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.thumbBg)
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Text(label, fontSize = 11.sp, color = palette.sub, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = palette.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ChargeDetailRow(label: String, value: String, valueColor: Color = AppTheme.palette.title) {
    val palette = AppTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 13.sp,
            color = palette.sub,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 1
        )
    }
}

@Composable
private fun ChargeDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(AppTheme.palette.line)
    )
}

private fun formatOneDecimal(value: Double): String =
    String.format(Locale.ROOT, "%.1f", value)

/** 充电方式按功率粗分：20 kW 以上视为直流快充，以下为交流慢充；无功率时显示 --。 */
private fun chargingModeLabel(powerKw: Double?): String = when {
    powerKw == null -> "--"
    powerKw >= 20.0 -> "直流快充"
    else -> "交流慢充"
}

/** 剩余充电分钟数格式化为「X 小时 Y 分」；<=0 或缺失返回 null。 */
internal fun formatChargingRemainingMinutes(minutes: Int?): String? {
    val total = minutes?.takeIf { it > 0 } ?: return null
    val hours = total / 60
    val mins = total % 60
    return when {
        hours > 0 && mins > 0 -> "$hours 小时 $mins 分"
        hours > 0 -> "$hours 小时"
        else -> "$mins 分钟"
    }
}
