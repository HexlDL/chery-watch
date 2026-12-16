package com.hexl.chery.watch.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

sealed interface SessionPayload {
    data class LoggedIn(val session: WatchSession, val updatedAt: Long) : SessionPayload
    data object LoggedOut : SessionPayload
}

/**
 * 手表与手机之间的会话通道（Wear Data Layer）：
 * - 手机登录后把 AuthSession 写入 /chery/session，手表监听并加密保存；
 * - 手表未登录时给手机发 /chery/request_session，手机端 WearSyncService 重新推送；
 * - 手机退出登录写入 loggedIn=false，手表清除本地会话。
 */
class WearSessionSync(context: Context) {
    private val appContext = context.applicationContext
    private val dataClient by lazy { Wearable.getDataClient(appContext) }
    private val messageClient by lazy { Wearable.getMessageClient(appContext) }
    private val nodeClient by lazy { Wearable.getNodeClient(appContext) }

    fun sessionFlow(): Flow<SessionPayload> = callbackFlow {
        val listener = com.google.android.gms.wearable.DataClient.OnDataChangedListener { events ->
            val payload = runCatching {
                var latest: SessionPayload? = null
                var latestAt = Long.MIN_VALUE
                for (event in events) {
                    if (event.type == com.google.android.gms.wearable.DataEvent.TYPE_DELETED) continue
                    val item = event.dataItem
                    if (item.uri.path != PATH_SESSION) continue
                    val payloadCandidate = item.toPayload() ?: continue
                    val at = DataMapItem.fromDataItem(item).dataMap.getLong("updatedAt", 0L)
                    if (at >= latestAt) {
                        latestAt = at
                        latest = payloadCandidate
                    }
                }
                latest
            }.getOrNull()
            if (payload != null) trySend(payload)
            events.release()
        }
        try {
            dataClient.addListener(
                listener,
                SESSION_URI,
                com.google.android.gms.wearable.DataClient.FILTER_LITERAL
            )
        } catch (e: Exception) {
            Log.d(TAG, "addListener failed: ${e.javaClass.simpleName}")
        }
        awaitClose {
            runCatching { dataClient.removeListener(listener) }
        }
    }

    /** 冷启动时主动读一次本地缓存的 DataItem（手机可能在手表 App 安装前就已同步）。 */
    suspend fun pullLatest(): SessionPayload? = withContext(Dispatchers.IO) {
        try {
            val buffer = Tasks.await(dataClient.getDataItems(SESSION_URI), 4, TimeUnit.SECONDS)
            try {
                var latest: SessionPayload? = null
                var latestAt = Long.MIN_VALUE
                for (item in buffer) {
                    if (item.uri.path != PATH_SESSION) continue
                    val payload = item.toPayload() ?: continue
                    val at = DataMapItem.fromDataItem(item).dataMap.getLong("updatedAt", 0L)
                    if (at >= latestAt) {
                        latestAt = at
                        latest = payload
                    }
                }
                latest
            } finally {
                buffer.release()
            }
        } catch (e: Exception) {
            Log.d(TAG, "pullLatest failed: ${e.javaClass.simpleName}")
            null
        }
    }

    /** 请手机把当前登录会话重新推一次；返回是否至少找到了一个已连接节点。 */
    suspend fun requestFromPhone(): Boolean = withContext(Dispatchers.IO) {
        try {
            val nodes = Tasks.await(nodeClient.connectedNodes, 4, TimeUnit.SECONDS)
            if (nodes.isEmpty()) return@withContext false
            var sent = false
            nodes.forEach { node ->
                runCatching {
                    Tasks.await(
                        messageClient.sendMessage(node.id, PATH_REQUEST_SESSION, ByteArray(0)),
                        4,
                        TimeUnit.SECONDS
                    )
                    sent = true
                }
            }
            sent
        } catch (e: Exception) {
            Log.d(TAG, "requestFromPhone failed: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun com.google.android.gms.wearable.DataItem.toPayload(): SessionPayload? {
        val map = runCatching { DataMapItem.fromDataItem(this).dataMap }.getOrNull() ?: return null
        if (!map.getBoolean("loggedIn", true)) return SessionPayload.LoggedOut
        val json = map.getString("json").orEmpty()
        val session = WatchSession.fromJson(json) ?: return null
        return SessionPayload.LoggedIn(session, map.getLong("updatedAt", 0L))
    }

    companion object {
        private const val TAG = "WearSessionSync"
        const val PATH_SESSION = "/chery/session"
        const val PATH_REQUEST_SESSION = "/chery/request_session"
        val SESSION_URI: Uri = Uri.parse("wear://*/chery/session")
    }
}
