package com.hexl.chery.watch.wearsync

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.hexl.chery.watch.data.AuthSession
import com.hexl.chery.watch.data.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * 手机 → 手表会话同步（Wear Data Layer）。
 *
 * 手表端不需要在手表上输入手机号和验证码：手机登录后把完整 AuthSession
 * 写入 /chery/session，手表 App 监听并加密保存，之后车况与车控由手表独立访问车云。
 * 退出登录时写入 loggedIn=false，手表清除本地会话。
 * 没有配对手表或未安装手表 App 时，Data Layer 调用失败会被静默忽略，不影响手机端使用。
 */
object WearSessionBridge {
    private const val TAG = "WearSessionBridge"
    const val PATH_SESSION = "/chery/session"
    const val PATH_REQUEST_SESSION = "/chery/request_session"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun push(context: Context, session: AuthSession) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                val request = PutDataMapRequest.create(PATH_SESSION).apply {
                    dataMap.putString("json", session.toJson())
                    dataMap.putBoolean("loggedIn", true)
                    dataMap.putLong("updatedAt", System.currentTimeMillis())
                }.asPutDataRequest().setUrgent()
                Tasks.await(Wearable.getDataClient(appContext).putDataItem(request), 8, TimeUnit.SECONDS)
                Log.d(TAG, "session pushed to watch")
            }.onFailure {
                Log.d(TAG, "push skipped: ${it.javaClass.simpleName}")
            }
        }
    }

    fun clear(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                val request = PutDataMapRequest.create(PATH_SESSION).apply {
                    dataMap.putBoolean("loggedIn", false)
                    dataMap.putLong("updatedAt", System.currentTimeMillis())
                }.asPutDataRequest().setUrgent()
                Tasks.await(Wearable.getDataClient(appContext).putDataItem(request), 8, TimeUnit.SECONDS)
                Log.d(TAG, "logout pushed to watch")
            }.onFailure {
                Log.d(TAG, "clear skipped: ${it.javaClass.simpleName}")
            }
        }
    }

    /** 按当前本地会话推送；手表端收到 loggedIn=false 会回到未登录引导页。 */
    fun syncCurrent(context: Context) {
        val session = SessionStore(context).currentSession()
        if (session != null) push(context, session) else clear(context)
    }
}
