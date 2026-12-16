package com.hexl.chery.watch.ui.widgets

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hexl.chery.watch.ui.home.LineIcon
import com.hexl.chery.watch.ui.theme.AppTheme
import com.hexl.chery.watch.widget.WidgetConfig
import com.hexl.chery.watch.widget.WidgetKind
import com.hexl.chery.watch.widget.WidgetSnapshot
import com.hexl.chery.watch.widget.WidgetStore
import com.hexl.chery.watch.widget.WidgetStyle
import com.hexl.chery.watch.widget.WidgetSync

/** 桌面小组件管理页：已添加实例、按尺寸添加到桌面。 */
@Composable
fun WidgetManageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { WidgetStore(context) }
    var added by remember { mutableStateOf(emptyList<WidgetConfig>()) }
    var snapshot by remember { mutableStateOf<WidgetSnapshot?>(null) }
    var styleTarget by remember { mutableStateOf<WidgetConfig?>(null) }

    fun refresh() {
        added = WidgetSync.addedConfigs(context, WidgetKind.desktopKinds)
        snapshot = store.snapshot()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        refresh()
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val palette = AppTheme.palette
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.pageBg)
            .statusBarsPadding()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(palette.accentSoft, palette.pageBg.copy(alpha = 0f))
                    )
                )
        )
        Column(modifier = Modifier.fillMaxSize()) {
        WidgetTopBar("桌面小组件", onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp)
        ) {
            Text(
                "${added.size} 个已添加",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp)
            )
            Spacer(Modifier.height(16.dp))
            SectionTitleRow("已添加的小组件", "${added.size} 个")
            if (added.isEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.cardBg),
                    border = BorderStroke(1.dp, palette.line),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Text(
                        "还没有添加小组件，从下方选择尺寸添加到桌面。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.cardBg),
                    border = BorderStroke(1.dp, palette.line),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column {
                        added.forEachIndexed { index, config ->
                            AddedWidgetRow(
                                config = config,
                                snapshot = snapshot,
                                onOpen = {
                                    context.startActivity(
                                        WidgetConfigActivity.intent(context, config.appWidgetId)
                                    )
                                },
                                onStyle = { styleTarget = config }
                            )
                            if (index != added.lastIndex) WidgetRowDivider(74.dp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            SectionTitle("添加到桌面")
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = palette.cardBg),
                border = BorderStroke(1.dp, palette.line),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column {
                    WidgetKind.desktopKinds.forEachIndexed { index, kind ->
                        AddWidgetRow(
                            kind = kind,
                            onConfigure = {
                                context.startActivity(WidgetConfigActivity.templateIntent(context, kind))
                            },
                            onAdd = {
                                val ok = WidgetSync.pin(context, kind)
                                Toast.makeText(
                                    context,
                                    if (ok) "已发起添加到桌面请求" else "当前桌面不支持直接添加，请长按桌面空白处手动添加",
                                    Toast.LENGTH_SHORT
                                ).show()
                                refresh()
                            }
                        )
                        if (index != WidgetKind.desktopKinds.lastIndex) WidgetRowDivider(66.dp)
                    }
                }
            }
            Text(
                "点击「添加到桌面」会直接添加到桌面最后一屏；若未看到卡片，请左右滑动桌面查找。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)
            )
        }
        }
    }

    styleTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { styleTarget = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = palette.cardBg,
            title = { Text("小组件样式") },
            text = {
                Column {
                    WidgetStyle.entries.forEach { style ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    store.updateStyle(target.appWidgetId, target.kind, style)
                                    WidgetSync.updateKind(context, target.kind)
                                    styleTarget = null
                                    refresh()
                                }
                                .padding(horizontal = 6.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                style.label,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            if (style == target.style) {
                                Text(
                                    "当前",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { styleTarget = null }) { Text("关闭") }
            }
        )
    }
}

@Composable
private fun WidgetTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            LineIcon("back", MaterialTheme.colorScheme.onSurface, Modifier.size(24.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun SectionTitleRow(title: String, trailing: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            modifier = Modifier.weight(1f),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            trailing,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WidgetRowDivider(inset: Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = inset)
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    )
}

@Composable
private fun RowIconBox(icon: String, size: Int = 38) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        LineIcon(icon, MaterialTheme.colorScheme.onSecondaryContainer, Modifier.size(20.dp))
    }
}

@Composable
private fun AddedWidgetRow(
    config: WidgetConfig,
    snapshot: WidgetSnapshot?,
    onOpen: () -> Unit,
    onStyle: () -> Unit
) {
    val vehicle = snapshot?.displayName ?: "我的爱车"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIconBox("widget", 42)
        Spacer(Modifier.width(12.dp))
        Text(
            "${config.kind.sizeLabel} · $vehicle",
            modifier = Modifier.weight(1f),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            config.style.label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onStyle)
                .padding(horizontal = 6.dp, vertical = 4.dp)
        )
        Spacer(Modifier.width(2.dp))
        LineIcon("chevron_right", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp))
    }
}

@Composable
private fun AddWidgetRow(kind: WidgetKind, onConfigure: () -> Unit, onAdd: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onAdd)
            .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            LineIcon("add", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            kind.title,
            modifier = Modifier.weight(1f),
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .clickable(onClick = onConfigure)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                "配置",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            "添加到桌面",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(2.dp))
        LineIcon("chevron_right", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp))
    }
}
