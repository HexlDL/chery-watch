package com.hexl.chery.watch.wearsync

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.hexl.chery.watch.data.SessionStore

/**
 * 手表在未登录/令牌失效时发来 /chery/request_session，
 * 这里把手机当前会话重新推一次；没有登录态则明确推 loggedIn=false。
 */
class WearSyncService : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != WearSessionBridge.PATH_REQUEST_SESSION) return
        WearSessionBridge.syncCurrent(applicationContext)
    }
}
