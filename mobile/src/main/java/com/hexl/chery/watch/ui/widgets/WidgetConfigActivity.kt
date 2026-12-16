package com.hexl.chery.watch.ui.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexl.chery.watch.ui.home.LineIcon
import com.hexl.chery.watch.ui.theme.AppTheme
import com.hexl.chery.watch.ui.theme.CherywatchTheme
import com.hexl.chery.watch.widget.WidgetAction
import com.hexl.chery.watch.widget.WidgetConfig
import com.hexl.chery.watch.widget.WidgetKind
import com.hexl.chery.watch.widget.WidgetStore
import com.hexl.chery.watch.widget.WidgetStyle
import com.hexl.chery.watch.widget.WidgetSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 单个桌面小组件的配置页：选择显示的动作及顺序、增减动作；也支持给未添加的尺寸预设配置。 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appWidgetId = intent.getIntExtra(
            EXTRA_WIDGET_ID,
            intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        )
        val templateKind = WidgetKind.fromKey(intent.getStringExtra(EXTRA_KIND))
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID && templateKind == null) {
            finish()
            return
        }
        setContent {
            CherywatchTheme {
                WidgetConfigScreen(
                    appWidgetId = appWidgetId,
                    templateKind = templateKind,
                    onFinish = { finish() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_WIDGET_ID = "appWidgetId"
        const val EXTRA_KIND = "widgetKind"

        fun intent(context: Context, appWidgetId: Int): Intent =
            Intent(context, WidgetConfigActivity::class.java)
                .putExtra(EXTRA_WIDGET_ID, appWidgetId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)

        /** 给尚未添加到桌面的尺寸预设动作，添加后自动生效。 */
        fun templateIntent(context: Context, kind: WidgetKind): Intent =
            Intent(context, WidgetConfigActivity::class.java)
                .putExtra(EXTRA_KIND, kind.key)
    }
}

@Composable
private fun WidgetConfigScreen(
    appWidgetId: Int,
    templateKind: WidgetKind?,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { WidgetStore(context) }
    val isTemplate = templateKind != null
    val kind = remember(appWidgetId, templateKind) {
        templateKind ?: run {
            val info = AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)
            WidgetSync.kindOfProvider(info?.provider?.className)
                ?: store.savedConfigs().firstOrNull { it.appWidgetId == appWidgetId }?.kind
                ?: WidgetKind.CONDITION_4X2
        }
    }
    val initial = remember(appWidgetId, kind, isTemplate) {
        if (isTemplate) {
            val template = store.templateConfig(kind)
            WidgetConfig(
                appWidgetId = -1,
                kind = kind,
                actions = template?.actions ?: WidgetConfig.defaultActions(kind),
                style = template?.style ?: WidgetStyle.PORCELAIN_LIGHT
            )
        } else {
            store.config(appWidgetId, kind)
        }
    }
    var actions by remember(appWidgetId, kind, isTemplate) { mutableStateOf(initial.actions) }
    val scope = rememberCoroutineScope()
    val palette = AppTheme.palette
    val muted = palette.sub

    Scaffold(
        containerColor = palette.pageBg,
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onFinish,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.tagBg,
                        contentColor = palette.title
                    )
                ) {
                    Text("取消", style = MaterialTheme.typography.titleMedium)
                }
                Button(
                    onClick = {
                        if (isTemplate) {
                            store.saveTemplate(kind, actions, initial.style)
                            Toast.makeText(context, "已保存配置，添加该尺寸小组件后生效", Toast.LENGTH_SHORT).show()
                            onFinish()
                        } else {
                            store.saveConfig(initial.copy(actions = actions))
                            scope.launch {
                                withContext(Dispatchers.IO) { WidgetSync.updateKind(context, kind) }
                                onFinish()
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = Color.White
                    )
                ) {
                    Text("保存", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(200.dp)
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
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onFinish) {
                    LineIcon("back", MaterialTheme.colorScheme.onSurface, Modifier.size(24.dp))
                }
                Text(
                    "配置小组件",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                kind.configSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp)
            )
            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "动作",
                    modifier = Modifier.weight(1f),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (kind.maxActions > 0) {
                    Text(
                        "显示 ${actions.size} / ${kind.maxActions}",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            if (kind.maxActions == 0) {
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
                        "状态条仅展示车况、电量与锁车状态，无需配置动作。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                Spacer(Modifier.height(20.dp))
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
                    Column(Modifier.padding(vertical = 4.dp)) {
                        actions.forEachIndexed { index, action ->
                            SelectedActionRow(action) { actions = actions - action }
                            if (index != actions.lastIndex) ConfigDivider(72.dp)
                        }
                        val remaining = WidgetAction.entries.filter { it !in actions }
                        if (remaining.isNotEmpty()) {
                            if (actions.isNotEmpty()) ConfigDivider(0.dp)
                            Text(
                                "更多可添加动作",
                                style = MaterialTheme.typography.bodySmall,
                                color = muted,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)
                            )
                            remaining.forEachIndexed { index, action ->
                                AvailableActionRow(action) {
                                    if (actions.size >= kind.maxActions) {
                                        Toast.makeText(
                                            context,
                                            "最多显示 ${kind.maxActions} 个动作",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        actions = actions + action
                                    }
                                }
                                if (index != remaining.lastIndex) ConfigDivider(72.dp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
            }
        }
    }
}

@Composable
private fun ConfigDivider(inset: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = inset)
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    )
}

@Composable
private fun ActionIconBox(icon: String) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        LineIcon(icon, MaterialTheme.colorScheme.onSecondaryContainer, Modifier.size(20.dp))
    }
}

@Composable
private fun SelectedActionRow(action: WidgetAction, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineIcon("drag", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        ActionIconBox(action.icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(action.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "已显示",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = true, onCheckedChange = { onRemove() })
        IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
            LineIcon("close", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun AvailableActionRow(action: WidgetAction, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(26.dp))
        ActionIconBox(action.icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(action.label, fontSize = 15.sp)
            Text(
                "未添加",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = false, onCheckedChange = { onClick() })
    }
}
