package com.hexl.chery.watch.widget

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.hexl.chery.watch.MainActivity
import com.hexl.chery.watch.R
import com.hexl.chery.watch.data.VehicleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 桌面小组件动作的执行服务。
 *
 * 广播接收器的生命周期只有约 10 秒，而车控指令下发 + 回执等待最长可达 20 秒，
 * 直接在广播里 goAsync 会被系统判定广播超时（bg anr）并杀掉进程，表现为点击无反应。
 * 因此接收器只负责拉起前台服务，实际执行放到这里串行进行。
 */
class WidgetActionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = Channel<WidgetAction>(Channel.UNLIMITED)

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        scope.launch {
            for (action in queue) {
                runAction(action)
                if (queue.isEmpty) {
                    // 结果通知短暂停留后随服务一起结束。
                    delay(1_500)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = WidgetAction.fromKey(intent?.getStringExtra(EXTRA_ACTION))
        if (action == null) {
            if (queue.isEmpty) stopSelf(startId)
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification("正在执行「${action.label}」…", ongoing = true))
        Toast.makeText(applicationContext, "正在执行「${action.label}」…", Toast.LENGTH_SHORT).show()
        queue.trySend(action)
        return START_NOT_STICKY
    }

    private suspend fun runAction(action: WidgetAction) {
        val message = try {
            withContext(Dispatchers.IO) { WidgetActionRunner.run(applicationContext, action) }
        } catch (e: Exception) {
            "${action.label}失败：${VehicleRepository.friendlyError(e)}"
        }
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        updateNotification(message)
        // 回执之后刷新一次车况并写回快照；刷新失败不影响本次结果提示。
        withContext(Dispatchers.IO) {
            runCatching { WidgetSync.refreshFromSession(applicationContext) }
        }
        WidgetSync.updateAll(applicationContext)
    }

    override fun onDestroy() {
        queue.close()
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "桌面小组件动作", NotificationManager.IMPORTANCE_LOW).apply {
                description = "桌面小组件执行车控动作的进度与结果"
                setShowBadge(false)
            }
        )
    }

    private fun buildNotification(text: String, ongoing: Boolean = false): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_stat)
            .setContentTitle("捷途车联")
            .setContentText(text)
            .setContentIntent(openAppIntent())
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(text, ongoing = false))
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            30_000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val CHANNEL_ID = "widget_actions"
        private const val NOTIFICATION_ID = 20_001
        private const val EXTRA_ACTION = "widget_action"

        fun intent(context: Context, action: WidgetAction): Intent =
            Intent(context, WidgetActionService::class.java)
                .putExtra(EXTRA_ACTION, action.key)
    }
}
