package com.hexl.chery.watch.ui.main

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hexl.chery.watch.data.TripPoint
import com.hexl.chery.watch.data.TripSegment
import com.hexl.chery.watch.data.VehicleOverview
import com.hexl.chery.watch.ui.home.LineIcon
import com.hexl.chery.watch.ui.theme.AppTheme
import com.hexl.chery.watch.ui.theme.DialogSystemBars
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

// 行程页配色随系统深浅模式切换，统一取自 AppTheme.palette。
internal val TripPageBg: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.pageBg

internal val TripCardBg: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.cardBg

/** 主色实底：选中胶囊、按钮等白字压在上面时使用。 */
internal val TripAccent: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.accent

/** 主色文字/图标：铺在页面或卡片上时使用，深色模式下更亮。 */
internal val TripAccentText: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.accentText

internal val TripAccentSoft: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.accentSoft

internal val TripTitle: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.title

internal val TripSub: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.sub

private val TripLine: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.line

private val TripThumbBg: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.thumbBg

private val TripStartDot: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.startDot

private val TripErrorBg: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.errorBg

private val TripErrorFg: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.palette.errorFg

private val WEEK_LABELS = arrayOf("一", "二", "三", "四", "五", "六", "日")
private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

private data class DayCell(val date: String, val week: String, val day: String, val hasData: Boolean)

/** 行程页：近 7 天日期条 + 当天汇总 + 最近一次 + 当天行程分段。 */
@Composable
fun TripsTab(state: MainUiState, onEvent: (MainEvent) -> Unit) {
    // 详情页覆盖在列表之上：返回时回到原来的日期与滚动位置。
    state.tripDetail?.let { segment ->
        BackHandler { onEvent(MainEvent.TripDetailClosed) }
        TripDetailScreen(segment, state.overview, onEvent)
        return
    }

    var showPicker by remember { mutableStateOf(false) }
    val trips = state.trips
    val today = remember { LocalDate.now() }
    val cells = remember(trips.days, trips.selectedDate) {
        (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            DayCell(
                date = date.format(DATE_FORMAT),
                week = WEEK_LABELS[date.dayOfWeek.value - 1],
                day = "%02d".format(date.dayOfMonth),
                hasData = date.format(DATE_FORMAT) in trips.days
            )
        }
    }
    val selectedDay = remember(trips.selectedDate) {
        runCatching { LocalDate.parse(trips.selectedDate, DATE_FORMAT) }.getOrNull()
    }
    val headerSubtitle = when {
        selectedDay == null -> "近 7 天行程"
        selectedDay == today -> "今天 · ${selectedDay.monthValue}月${selectedDay.dayOfMonth}日"
        else -> "${selectedDay.monthValue}月${selectedDay.dayOfMonth}日 · 周${
            WEEK_LABELS[selectedDay.dayOfWeek.value - 1]
        }"
    }
    val outsideWeek = trips.selectedDate.isNotEmpty() && cells.none { it.date == trips.selectedDate }

    if (showPicker) {
        // 打开时定位到当前选中的日期，而不是空白。
        val initialMillis = remember(trips.selectedDate) {
            runCatching {
                LocalDate.parse(trips.selectedDate, DATE_FORMAT)
                    .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrNull()
        }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        val pickerAccent = TripAccent
        val pickerAccentText = TripAccentText
        val pickerColors = DatePickerDefaults.colors(
            containerColor = TripCardBg,
            titleContentColor = TripSub,
            headlineContentColor = TripSub,
            weekdayContentColor = TripSub,
            subheadContentColor = TripTitle,
            navigationContentColor = TripSub,
            dayContentColor = TripTitle,
            selectedDayContainerColor = pickerAccent,
            selectedDayContentColor = Color.White,
            todayContentColor = pickerAccentText,
            todayDateBorderColor = pickerAccentText,
            yearContentColor = TripTitle,
            currentYearContentColor = pickerAccentText,
            selectedYearContainerColor = pickerAccent,
            selectedYearContentColor = Color.White,
            dividerColor = TripLine
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            colors = pickerColors,
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val picked = java.time.Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC).toLocalDate()
                        onEvent(MainEvent.TripDateSelected(picked.format(DATE_FORMAT)))
                    }
                    showPicker = false
                }) {
                    Text("查看", fontSize = 15.sp, color = TripAccentText)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text("取消", fontSize = 15.sp, color = TripAccentText)
                }
            }
        ) {
            DatePicker(
                state = pickerState,
                showModeToggle = false,
                colors = pickerColors,
                title = {
                    Text(
                        "选择日期",
                        fontSize = 13.sp,
                        color = TripSub,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 12.dp)
                    )
                }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TripPageBg)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(TripAccentSoft, TripPageBg.copy(alpha = 0f))
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "行程",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = TripTitle
                )
                Spacer(Modifier.height(2.dp))
                Text(headerSubtitle, fontSize = 12.sp, color = TripSub)
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(TripCardBg)
                    .border(1.dp, TripLine, CircleShape)
                    .clickable { onEvent(MainEvent.TripsRefresh) },
                contentAlignment = Alignment.Center
            ) {
                LineIcon("refresh", TripTitle, Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(TripAccentSoft)
                    .clickable { showPicker = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("选择日期", fontSize = 12.sp, color = TripAccentText, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(14.dp))

        // 日期条：7 个等宽胶囊放在一张白色卡片里。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(TripCardBg)
                .border(1.dp, TripLine, RoundedCornerShape(24.dp))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            cells.forEach { cell ->
                DatePill(
                    cell = cell,
                    selected = cell.date == trips.selectedDate,
                    onClick = { onEvent(MainEvent.TripDateSelected(cell.date)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        // 通过日期选择器跳到 7 天以外时，补一行提示，避免用户找不到当前查看的是哪一天。
        if (outsideWeek) {
            Spacer(Modifier.height(8.dp))
            Text("已选 ${trips.selectedDate}", fontSize = 12.sp, color = TripSub)
        }

        if (trips.segments.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            DaySummaryCard(
                segments = trips.segments,
                totalKm = trips.totalKm,
                totalMinutes = trips.totalMinutes
            )
        }

        state.tripsError?.takeIf { trips.segments.isNotEmpty() }?.let { error ->
            Spacer(Modifier.height(10.dp))
            Text(error, fontSize = 12.sp, color = TripErrorFg)
        }

        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "当天行程",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = TripTitle,
                modifier = Modifier.weight(1f)
            )
            CountChip("${trips.segments.size} 段")
        }
        Spacer(Modifier.height(10.dp))

        when {
            state.tripsLoading && trips.segments.isEmpty() -> LoadingTripsCard()
            trips.segments.isEmpty() && state.tripsError != null -> TripsErrorCard(
                message = state.tripsError ?: "加载失败",
                onRetry = { onEvent(MainEvent.TripsRefresh) }
            )
            trips.segments.isEmpty() -> EmptyTripsCard()
            else -> trips.segments.forEach { segment ->
                SegmentCard(segment, onClick = { onEvent(MainEvent.TripDetailOpened(segment)) })
                Spacer(Modifier.height(10.dp))
            }
        }
        Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun DatePill(cell: DayCell, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val textColor = if (selected) Color.White else TripTitle
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) TripAccent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            cell.week,
            fontSize = 10.sp,
            color = if (selected) Color.White.copy(alpha = 0.82f) else TripSub
        )
        Spacer(Modifier.height(3.dp))
        Text(cell.day, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = textColor)
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(
                    when {
                        selected -> if (cell.hasData) Color.White else Color.White.copy(alpha = 0.4f)
                        cell.hasData -> TripAccentText
                        else -> Color.Transparent
                    }
                )
        )
    }
}

@Composable
private fun DaySummaryCard(segments: List<TripSegment>, totalKm: Double, totalMinutes: Double) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(TripCardBg)
            .border(1.dp, TripLine, RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(TripAccentText)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                "当天汇总",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TripTitle,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(TripAccentSoft)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    "${segments.size} 段行程",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TripAccentText
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            SummaryTile(
                label = "总里程",
                value = if (segments.isEmpty()) "--" else "%.1f".format(totalKm),
                unit = "km",
                valueSize = 28,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            val duration = formatDurationParts(totalMinutes)
            SummaryTile(
                label = "行驶时长",
                value = duration.first,
                unit = duration.second,
                valueSize = 28,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun SummaryTile(
    label: String,
    value: String,
    unit: String?,
    valueSize: Int,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(TripAccentSoft)
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Text(
            label,
            fontSize = 11.sp,
            color = TripSub
        )
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value,
                fontSize = valueSize.sp,
                fontWeight = FontWeight.Bold,
                color = TripTitle,
                maxLines = 1,
                softWrap = false
            )
            if (unit != null) {
                Spacer(Modifier.width(4.dp))
                Text(
                    unit,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = TripSub,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun SegmentCard(segment: TripSegment, onClick: () -> Unit) {
    val start = segment.startTime.takeIf { it.length >= 16 }?.substring(11, 16).orEmpty()
    val end = segment.endTime.takeIf { it.length >= 16 }?.substring(11, 16).orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(TripCardBg)
            .border(1.dp, TripLine, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左侧时间轴：出发时间在上、到达时间在下。
        Column(
            modifier = Modifier.width(42.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                start.ifEmpty { "--:--" },
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = TripTitle,
                maxLines = 1
            )
            Spacer(Modifier.height(5.dp))
            Box(
                Modifier
                    .width(1.dp)
                    .height(16.dp)
                    .background(TripLine)
            )
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(TripAccentText)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                end.ifEmpty { "--:--" },
                fontSize = 10.sp,
                color = TripSub,
                maxLines = 1
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                segmentTitle(segment),
                fontSize = 14.sp,
                color = TripTitle,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    segment.mileageKm?.let { "%.1f".format(it) } ?: "--",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TripTitle,
                    maxLines = 1
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    "km",
                    fontSize = 10.sp,
                    color = TripSub,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    formatDurationCn(segment.durationMinutes ?: 0.0),
                    fontSize = 11.sp,
                    color = TripSub,
                    maxLines = 1
                )
            }
            val speed = buildString {
                segment.avgSpeedKmh?.let { append("均速 %.1f".format(it)) }
                segment.maxSpeedKmh?.let {
                    if (isNotEmpty()) append(" · ")
                    append("最高 %.1f km/h".format(it))
                }
            }
            if (speed.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(speed, fontSize = 11.sp, color = TripSub, maxLines = 1)
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TrackThumb(segment.points, Modifier.size(width = 64.dp, height = 54.dp))
            Spacer(Modifier.width(2.dp))
            LineIcon("chevron_right", TripSub, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun CountChip(text: String, solid: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (solid) TripCardBg else TripAccentSoft)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(text, fontSize = 11.sp, color = TripAccentText)
    }
}

@Composable
private fun LoadingTripsCard() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(TripCardBg)
            .border(1.dp, TripLine, RoundedCornerShape(22.dp))
            .padding(vertical = 28.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(color = TripAccentText, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text("正在加载行程…", fontSize = 12.sp, color = TripSub)
    }
}

@Composable
private fun EmptyTripsCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(TripCardBg)
            .border(1.dp, TripLine, RoundedCornerShape(22.dp))
            .padding(vertical = 34.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(TripAccentSoft),
            contentAlignment = Alignment.Center
        ) {
            LineIcon("car", TripAccentText, Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("当天暂无行程", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TripTitle)
        Spacer(Modifier.height(6.dp))
        Text(
            "换一个日期看看，或点击刷新重新获取",
            fontSize = 12.sp,
            color = TripSub,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TripsErrorCard(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(TripCardBg)
            .border(1.dp, TripLine, RoundedCornerShape(22.dp))
            .padding(vertical = 24.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(message, fontSize = 12.sp, color = TripErrorFg, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(TripErrorBg)
                .clickable(onClick = onRetry)
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text("重试", fontSize = 12.sp, color = TripErrorFg, fontWeight = FontWeight.Medium)
        }
    }
}

/** 轨迹缩略图：点集按外接矩形归一化后连线，起点绿、终点紫。 */
@Composable
private fun TrackThumb(points: List<TripPoint>, modifier: Modifier = Modifier) {
    val lineColor = TripAccentText
    val endColor = TripAccentText
    val startColor = TripStartDot
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(TripThumbBg)
            .padding(9.dp)
    ) {
        if (points.size < 2) return@Canvas
        val minLon = points.minOf { it.lon }
        val maxLon = points.maxOf { it.lon }
        val minLat = points.minOf { it.lat }
        val maxLat = points.maxOf { it.lat }
        val lonSpan = (maxLon - minLon).takeIf { abs(it) > 1e-9 } ?: 1.0
        val latSpan = (maxLat - minLat).takeIf { abs(it) > 1e-9 } ?: 1.0
        val w = size.width
        val h = size.height
        fun map(point: TripPoint) = Offset(
            ((point.lon - minLon) / lonSpan * w).toFloat(),
            ((maxLat - point.lat) / latSpan * h).toFloat()
        )
        val start = map(points.first())
        val path = Path().apply {
            moveTo(start.x, start.y)
            points.drop(1).forEach { point ->
                val p = map(point)
                lineTo(p.x, p.y)
            }
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawCircle(startColor, 2.6.dp.toPx(), start)
        drawCircle(endColor, 2.6.dp.toPx(), map(points.last()))
    }
}

private fun segmentTitle(segment: TripSegment): String {
    val start = segment.startLabel.ifEmpty { "起点" }
    val end = segment.endLabel.ifEmpty { "终点" }
    return "$start → $end"
}

private fun timeRange(segment: TripSegment): String {
    val start = segment.startTime.takeIf { it.length >= 16 }?.substring(11, 16).orEmpty()
    val end = segment.endTime.takeIf { it.length >= 16 }?.substring(11, 16).orEmpty()
    return when {
        start.isNotEmpty() && end.isNotEmpty() -> "$start → $end"
        start.isNotEmpty() -> "$start 出发"
        else -> ""
    }
}

/** 「最近一次」与当天分段指向同一行程时，取字段更全（含轨迹与速度）的那份。 */
internal fun mergeRecent(recent: TripSegment, segments: List<TripSegment>): TripSegment {
    val match = segments.firstOrNull { candidate ->
        candidate.startLabel == recent.startLabel &&
            candidate.endLabel == recent.endLabel &&
            candidate.mileageKm != null && recent.mileageKm != null &&
            abs(candidate.mileageKm - recent.mileageKm) < 0.15
    } ?: return recent
    return if (match.points.size >= recent.points.size && match.maxSpeedKmh != null) match else recent
}

/** 详情页时间行：带上日期，避免从历史日期进入时不知道是哪天的行程。 */
internal fun detailTimeText(segment: TripSegment): String {
    val date = segment.startTime.takeIf { it.length >= 10 }
        ?.substring(5, 10)?.replace("-", "/")
        .orEmpty()
    val range = timeRange(segment)
    return when {
        date.isNotEmpty() && range.isNotEmpty() -> "$date · $range"
        range.isNotEmpty() -> range
        else -> date
    }
}

/** 单次行程耗电估算结果：percentUsed 为电量百分比，kwhUsed 在缺少容量口径时为 null。 */
internal data class TripEnergyEstimate(val percentUsed: Double, val kwhUsed: Double?)

/** CLTC 工况假设电耗（kWh/100km），仅用于由标称续航反推电池包容量。 */
private const val ASSUMED_CLTC_KWH_PER_100KM = 13.0

/**
 * 本地估算单次行程耗电：云端行程接口不返回电量消耗（纯电车 fuelConsumption 恒为 0）。
 * 按当前车况的剩余电量与剩余续航估算满电续航，再按行程里程占比折算耗电比例；
 * 耗电量 = 耗电比例 × 电池容量（由 CLTC 续航换算，仅为估算，界面需注明）。
 */
internal fun estimateTripEnergy(
    segment: TripSegment,
    overview: VehicleOverview?
): TripEnergyEstimate? {
    if (overview == null || !overview.isEnergyBattery) return null
    val km = segment.mileageKm?.takeIf { it > 0.0 } ?: return null
    val soc = overview.energyPercent?.takeIf { it > 0.0 } ?: return null
    val range = overview.rangeKm?.takeIf { it > 0.0 } ?: return null
    // 满电续航 = range * 100 / soc，故 km 对应的电量占比 = km * soc / range。
    val percent = (km * soc / range).coerceIn(0.0, 100.0)
    val capacityKwh = overview.rangeCltcKm?.takeIf { it > 0.0 }
        ?.times(ASSUMED_CLTC_KWH_PER_100KM / 100.0)
    val kwh = capacityKwh?.let { percent / 100.0 * it }
    return TripEnergyEstimate(percent, kwh)
}

/**
 * 行程详情：高德原生地图轨迹 + 分段统计，并提供「在高德地图中查看路线」。
 *
 * 地图优先用高德 Android 2D SDK 展示真实路网与轨迹；若 SDK 初始化/加载失败或超时，
 * 自动回退到本地 Canvas 轨迹图，底部按钮继续支持唤起高德 App 查看完整路线。
 */
@Composable
private fun TripDetailScreen(
    segment: TripSegment,
    overview: VehicleOverview?,
    onEvent: (MainEvent) -> Unit
) {
    val context = LocalContext.current
    val hasTrack = segment.points.size >= 2
    val energyEstimate = remember(segment, overview) { estimateTripEnergy(segment, overview) }
    var mapFallback by remember(segment.startTime, segment.endTime, segment.points.size) {
        mutableStateOf(false)
    }
    var mapExpanded by remember(segment.startTime, segment.endTime, segment.points.size) {
        mutableStateOf(false)
    }

    Column(Modifier.fillMaxSize().background(TripPageBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onEvent(MainEvent.TripDetailClosed) }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LineIcon("back", TripTitle, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("返回", fontSize = 14.sp, color = TripTitle)
                }
            }
            Text(
                "行程详情",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TripTitle,
                maxLines = 1
            )
            // 右侧留等宽空位，保证标题严格居中。
            Box(Modifier.weight(1f))
        }

        // 地图卡独立于下方滚动区域，避免外层 verticalScroll 抢占触摸导致地图无法双指缩放/拖动。
        Box(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .height(230.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(TripCardBg)
                .border(1.dp, TripLine, RoundedCornerShape(24.dp))
        ) {
            if (hasTrack) {
                if (mapFallback) {
                    TrackCanvas(
                        points = segment.points,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 58.dp)
                    )
                } else {
                    TripAmapView(
                        points = segment.points,
                        accentColor = TripAccent.toArgb(),
                        startColor = TripStartDot.toArgb(),
                        endColor = TripAccentText.toArgb(),
                        modifier = Modifier.fillMaxSize(),
                        active = !mapExpanded,
                        onFailed = { mapFallback = true }
                    )
                }
            } else {
                Text(
                    "该段没有轨迹点",
                    fontSize = 13.sp,
                    color = TripSub,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(TripThumbBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LegendDot(TripStartDot)
                        Spacer(Modifier.width(5.dp))
                        Text(segment.startLabel.ifEmpty { "起点" }, fontSize = 11.sp, color = TripTitle)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(TripThumbBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LegendDot(TripAccentText)
                        Spacer(Modifier.width(5.dp))
                        Text(segment.endLabel.ifEmpty { "终点" }, fontSize = 11.sp, color = TripTitle)
                    }
                }
            }

            if (hasTrack) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(TripThumbBg)
                        .clickable { mapExpanded = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LineIcon("expand", TripAccentText, Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "放大地图",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TripAccentText
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(TripCardBg)
                    .border(1.dp, TripLine, RoundedCornerShape(24.dp))
                    .padding(18.dp)
            ) {
                Text(
                    segmentTitle(segment),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TripTitle
                )
                val timeText = detailTimeText(segment)
                if (timeText.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp))
                    Text(timeText, fontSize = 12.sp, color = TripSub)
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    DetailMetricTile(
                        "里程",
                        segment.mileageKm?.let { "%.1f km".format(it) } ?: "--",
                        Modifier.weight(1f)
                    )
                    DetailMetricTile(
                        "时长",
                        formatDurationCn(segment.durationMinutes ?: 0.0),
                        Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    DetailMetricTile(
                        "平均速度",
                        segment.avgSpeedKmh?.let { "%.1f km/h".format(it) } ?: "--",
                        Modifier.weight(1f)
                    )
                    DetailMetricTile(
                        "最高速度",
                        segment.maxSpeedKmh?.let { "%.1f km/h".format(it) } ?: "--",
                        Modifier.weight(1f)
                    )
                }
                if (energyEstimate != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        DetailMetricTile(
                            "耗电比例",
                            "约 ${"%.1f".format(energyEstimate.percentUsed)}%",
                            Modifier.weight(1f)
                        )
                        DetailMetricTile(
                            "耗电量",
                            energyEstimate.kwhUsed?.let { "约 ${"%.1f".format(it)} kWh" } ?: "--",
                            Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "云端未提供单次行程耗电，以上按当前电量与续航本地估算，仅供参考",
                        fontSize = 10.sp,
                        color = TripSub
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Button(
                onClick = { openRouteInAmap(context, segment) },
                enabled = hasTrack,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TripAccent,
                    contentColor = Color.White
                )
            ) {
                LineIcon("shortcut", Color.White, Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (hasTrack) "在高德地图中查看路线" else "该段没有轨迹点",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(6.dp))
//            Text(
//                if (hasTrack) "调用高德地图按本段起终点规划行车路线" else "接口未返回该段轨迹，无法在地图上回放",
//                fontSize = 11.sp,
//                color = TripSub,
//                modifier = Modifier.fillMaxWidth(),
//                textAlign = TextAlign.Center
//            )
        }
    }

    if (mapExpanded && hasTrack) {
        ExpandedTrackDialog(
            segment = segment,
            onDismiss = { mapExpanded = false }
        )
    }
}

/**
 * 全屏放大地图：头部可返回，地图占满剩余区域，继续支持拖动/双指缩放；
 * SDK 失败时回退到放大的本地 Canvas 轨迹。
 */
@Composable
private fun ExpandedTrackDialog(segment: TripSegment, onDismiss: () -> Unit) {
    var mapFallback by remember(segment) { mutableStateOf(false) }
    var resetKey by remember(segment) { mutableStateOf(0) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        DialogSystemBars()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(TripPageBg)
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
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LineIcon("back", TripTitle, Modifier.size(20.dp))
                    }
                }
                Text(
                    "轨迹地图",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TripTitle,
                    maxLines = 1
                )
                Box(Modifier.weight(1f))
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(TripCardBg)
                    .border(1.dp, TripLine, RoundedCornerShape(24.dp))
            ) {
                if (mapFallback) {
                    TrackCanvas(
                        points = segment.points,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 28.dp, end = 28.dp, top = 64.dp, bottom = 72.dp)
                    )
                } else {
                    TripAmapView(
                        points = segment.points,
                        accentColor = TripAccent.toArgb(),
                        startColor = TripStartDot.toArgb(),
                        endColor = TripAccentText.toArgb(),
                        modifier = Modifier.fillMaxSize(),
                        resetKey = resetKey,
                        onFailed = { mapFallback = true }
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 16.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(TripThumbBg)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LegendDot(TripStartDot)
                            Spacer(Modifier.width(5.dp))
                            Text(segment.startLabel.ifEmpty { "起点" }, fontSize = 12.sp, color = TripTitle)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(TripThumbBg)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LegendDot(TripAccentText)
                            Spacer(Modifier.width(5.dp))
                            Text(segment.endLabel.ifEmpty { "终点" }, fontSize = 12.sp, color = TripTitle)
                        }
                    }
                }

                if (!mapFallback) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                            .size(40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(TripCardBg)
                            .border(1.dp, TripLine, RoundedCornerShape(999.dp))
                            .clickable { resetKey += 1 },
                        contentAlignment = Alignment.Center
                    ) {
                        LineIcon("refresh", TripAccentText, Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(TripThumbBg)
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Text(label, fontSize = 11.sp, color = TripSub)
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = TripTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LegendDot(color: Color) {
    Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
}

/** 详情页大图轨迹：按外接矩形等比缩放（含纬度余弦修正），避免被拉伸变形。 */
@Composable
private fun TrackCanvas(points: List<TripPoint>, modifier: Modifier = Modifier) {
    val accent = TripAccentText
    val startColor = TripStartDot
    val ringColor = TripCardBg
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val minLon = points.minOf { it.lon }
        val maxLon = points.maxOf { it.lon }
        val minLat = points.minOf { it.lat }
        val maxLat = points.maxOf { it.lat }
        val midLat = (minLat + maxLat) / 2
        val lonScale = cos(Math.toRadians(midLat)).toFloat().coerceIn(0.2f, 1f)

        val spanX = ((maxLon - minLon) * lonScale).toFloat().let { if (abs(it) < 1e-4f) 1e-4f else it }
        val spanY = (maxLat - minLat).toFloat().let { if (abs(it) < 1e-4f) 1e-4f else it }

        val scale = min(size.width / spanX, size.height / spanY)
        val drawW = spanX * scale
        val drawH = spanY * scale
        val offsetX = (size.width - drawW) / 2f
        val offsetY = (size.height - drawH) / 2f

        val offsets = points.map { point ->
            Offset(
                offsetX + ((point.lon - minLon) * lonScale * scale).toFloat(),
                offsetY + ((maxLat - point.lat) * scale).toFloat()
            )
        }
        val path = buildSmoothPath(offsets)

        // 先铺一层浅色宽线当作走笔，再压主色，视觉上更接近导航轨迹。
        drawPath(
            path = path,
            color = accent.copy(alpha = 0.14f),
            style = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = path,
            color = accent,
            style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        val start = offsets.first()
        val end = offsets.last()
        drawCircle(ringColor, 7.dp.toPx(), start)
        drawCircle(startColor, 4.5.dp.toPx(), start)
        drawCircle(ringColor, 7.dp.toPx(), end)
        drawCircle(accent, 4.5.dp.toPx(), end)
    }
}

/** 用相邻点中点做二次贝塞尔，把定位点的折线拉成平滑曲线。 */
private fun buildSmoothPath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points.first().x, points.first().y)
    if (points.size == 1) return path
    for (index in 1 until points.size) {
        val prev = points[index - 1]
        val current = points[index]
        path.quadraticBezierTo(prev.x, prev.y, (prev.x + current.x) / 2f, (prev.y + current.y) / 2f)
    }
    path.lineTo(points.last().x, points.last().y)
    return path
}

/**
 * 打开高德地图显示这段行程的起终点路线。
 *
 * 1. 先按高德 URI Scheme 唤起高德 App（`androidamap://route/plan`），指定包名，
 *    未安装时会直接抛 ActivityNotFoundException；
 * 2. 失败再退到 `uri.amap.com` 网页版（带 callnative=1，装了就还是会跳回 App）。
 *
 * 车端上报的是国内 GCJ-02 坐标，因此 coordinate=gaode，无需再做纠偏。
 */
private fun openRouteInAmap(context: Context, segment: TripSegment) {
    val start = segment.points.firstOrNull() ?: return
    val end = segment.points.lastOrNull() ?: return
    val fromName = segment.startLabel.ifEmpty { "起点" }
    val toName = segment.endLabel.ifEmpty { "终点" }

    val appUri = Uri.parse(
        "androidamap://route/plan/?sourceApplication=chery-watch" +
            "&slat=${start.lat}&slon=${start.lon}&sname=${Uri.encode(fromName)}" +
            "&dlat=${end.lat}&dlon=${end.lon}&dname=${Uri.encode(toName)}" +
            "&dev=0&t=0"
    )
    val appIntent = Intent(Intent.ACTION_VIEW, appUri).setPackage("com.autonavi.minimap")
    if (runCatching { context.startActivity(appIntent) }.isSuccess) return

    val webUri = Uri.parse(
        "https://uri.amap.com/navigation?from=${start.lon},${start.lat},${Uri.encode(fromName)}" +
            "&to=${end.lon},${end.lat},${Uri.encode(toName)}" +
            "&mode=car&policy=1&coordinate=gaode&callnative=1&src=chery-watch"
    )
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, webUri)) }
        .onFailure {
            Toast.makeText(context, "未找到可用的高德地图", Toast.LENGTH_SHORT).show()
        }
}

private fun formatDurationParts(minutes: Double): Pair<String, String> {
    val total = minutes.roundToInt().coerceAtLeast(0)
    if (total < 60) return total.toString() to "m"
    val hours = total / 60
    val rest = total % 60
    return hours.toString() to if (rest == 0) "h" else "h ${rest}m"
}

private fun formatDurationCn(minutes: Double): String {
    val (value, unit) = formatDurationParts(minutes)
    return "$value $unit"
}
