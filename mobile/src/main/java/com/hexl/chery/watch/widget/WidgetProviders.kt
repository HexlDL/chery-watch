package com.hexl.chery.watch.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.hexl.chery.watch.data.RangeModeStore
import com.hexl.chery.watch.data.SessionStore
import com.hexl.chery.watch.data.VehicleNameStore
import com.hexl.chery.watch.data.VehicleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 小组件与仓库 / Provider 之间的胶水：查询已添加实例、添加到桌面、统一刷新。 */
object WidgetSync {

    fun providerClass(kind: WidgetKind): Class<out BaseWidgetProvider> = when (kind) {
        WidgetKind.CONDITION_4X2 -> ConditionWidgetProvider::class.java
        WidgetKind.STATUS_4X1 -> StatusWidgetProvider::class.java
        WidgetKind.GRID_2X2 -> GridWidgetProvider::class.java
        WidgetKind.ACTIONS_2X1 -> ActionsWidgetProvider::class.java
        WidgetKind.QUICK_1X1 -> QuickWidgetProvider::class.java
    }

    fun kindOfProvider(className: String?): WidgetKind? =
        WidgetKind.entries.firstOrNull { providerClass(it).name == className }

    fun componentName(context: Context, kind: WidgetKind): ComponentName =
        ComponentName(context.applicationContext, providerClass(kind))

    /** 已添加的小组件实例（按类型顺序）；默认返回全部类型。 */
    fun addedConfigs(context: Context, kinds: List<WidgetKind> = WidgetKind.entries): List<WidgetConfig> {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val store = WidgetStore(app)
        return kinds.flatMap { kind ->
            manager.getAppWidgetIds(componentName(app, kind)).map { id ->
                store.config(id, kind)
            }
        }
    }

    /** 请求桌面弹出添加确认；桌面不支持时返回 false，由界面提示手动添加。 */
    fun pin(context: Context, kind: WidgetKind): Boolean {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        if (!manager.isRequestPinAppWidgetSupported) return false
        // 带上成功回调，部分桌面（如 MIUI）没有回调时不弹出添加确认。
        val callback = android.app.PendingIntent.getBroadcast(
            app,
            20_000 + kind.ordinal,
            Intent(app, WidgetActionReceiver::class.java).setAction(WidgetActionReceiver.ACTION_PINNED),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        return manager.requestPinAppWidget(componentName(app, kind), null, callback)
    }

    fun updateAll(context: Context) {
        WidgetKind.entries.forEach { updateKind(context, it) }
    }

    fun updateKind(context: Context, kind: WidgetKind) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val ids = manager.getAppWidgetIds(componentName(app, kind))
        if (ids.isEmpty()) return
        val store = WidgetStore(app)
        val snapshot = store.snapshot()
        ids.forEach { id ->
            manager.updateAppWidget(id, WidgetRenderer.build(app, store.config(id, kind), snapshot))
        }
    }

    /** 从已登录会话拉一次车况并写快照、刷新全部小组件；未登录或失败返回 false。 */
    suspend fun refreshFromSession(context: Context): Boolean {
        val app = context.applicationContext
        val session = SessionStore(app).currentSession() ?: return false
        val store = WidgetStore(app)
        val snapshot = store.snapshot()
        val repository = VehicleRepository.create(app, session)
        val vin = snapshot?.vin?.takeIf { it.isNotBlank() }
            ?: repository.vehicles().firstOrNull()?.vin
            ?: return false
        val data = repository.homeData(vin)
        val customName = VehicleNameStore(app).nameFor(vin)
        var name = customName ?: snapshot?.vehicleName.orEmpty()
        var plate = snapshot?.plate.orEmpty()
        if (name.isBlank() || snapshot?.vin != vin) {
            val info = runCatching { repository.vehicles().firstOrNull { it.vin == vin } }.getOrNull()
            if (info != null) {
                if (customName.isNullOrBlank()) name = info.name
                plate = info.plate
            }
        }
        store.saveSnapshot(
            WidgetSnapshot.fromOverview(
                vin,
                name,
                plate,
                data.overview,
                rangeMode = RangeModeStore(app).load()
            )
        )
        updateAll(app)
        return true
    }
}

abstract class BaseWidgetProvider : AppWidgetProvider() {

    abstract val kind: WidgetKind

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val app = context.applicationContext
        WidgetSync.updateKind(app, kind)
        if (appWidgetIds.isEmpty()) return
        refreshAsync(app)
    }

    override fun onReceive(context: Context, intent: Intent) {
        // 小米小部件按 miuiWidget 协议在曝光时下发该广播，收到后刷新快照与界面。
        if (intent.action == ACTION_MIUI_UPDATE) {
            val app = context.applicationContext
            WidgetSync.updateKind(app, kind)
            refreshAsync(app)
            return
        }
        super.onReceive(context, intent)
    }

    private fun refreshAsync(app: Context) {
        // 顺手刷新一次车况；网络失败时保留缓存快照，不影响小组件展示。
        // 广播给的时间只有约 10 秒，刷新超时主动收尾，避免触发 bg anr。
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                kotlinx.coroutines.withTimeoutOrNull(8_000) {
                    WidgetSync.refreshFromSession(app)
                }
            } catch (_: Exception) {
                // 保留本地快照
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val app = context.applicationContext
        val store = WidgetStore(app)
        appWidgetManager.updateAppWidget(
            appWidgetId,
            WidgetRenderer.build(app, store.config(appWidgetId, kind), store.snapshot())
        )
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val store = WidgetStore(context.applicationContext)
        appWidgetIds.forEach { store.deleteConfig(it) }
    }

    companion object {
        const val ACTION_MIUI_UPDATE = "miui.appwidget.action.APPWIDGET_UPDATE"
    }
}

class ConditionWidgetProvider : BaseWidgetProvider() {
    override val kind: WidgetKind = WidgetKind.CONDITION_4X2
}

class StatusWidgetProvider : BaseWidgetProvider() {
    override val kind: WidgetKind = WidgetKind.STATUS_4X1
}

class GridWidgetProvider : BaseWidgetProvider() {
    override val kind: WidgetKind = WidgetKind.GRID_2X2
}

class ActionsWidgetProvider : BaseWidgetProvider() {
    override val kind: WidgetKind = WidgetKind.ACTIONS_2X1
}

class QuickWidgetProvider : BaseWidgetProvider() {
    override val kind: WidgetKind = WidgetKind.QUICK_1X1
}

/** 桌面动作按钮广播：拉起前台服务执行指令，避免 10 秒广播超时被系统杀进程。 */
class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_PINNED) {
            WidgetSync.updateAll(context.applicationContext)
            return
        }
        if (intent.action != ACTION_CONTROL) return
        val action = WidgetAction.fromKey(intent.getStringExtra(EXTRA_ACTION)) ?: return
        val app = context.applicationContext
        runCatching { app.startForegroundService(WidgetActionService.intent(app, action)) }
            .onFailure {
                Toast.makeText(app, "请打开捷途车联后重试", Toast.LENGTH_SHORT).show()
            }
    }

    companion object {
        const val ACTION_CONTROL = "com.hexl.chery.watch.widget.CONTROL"
        const val ACTION_PINNED = "com.hexl.chery.watch.widget.PINNED"
        const val EXTRA_WIDGET_ID = "widget_id"
        const val EXTRA_ACTION = "widget_action"
    }
}
