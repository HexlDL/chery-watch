package com.hexl.chery.watch.data

import android.content.Context
import com.hexl.chery.watch.BuildConfig

/**
 * 演示模式开关（仅 debug 构建生效）：让手表在没有手机配对时也能查看完整界面。
 * 状态保存在普通的 SharedPreferences 中，不触碰加密会话存储。
 */
class WatchDemoPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("watch_demo", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = BuildConfig.DEBUG && prefs.getBoolean(KEY_DEMO, false)
        set(value) {
            prefs.edit().putBoolean(KEY_DEMO, value && BuildConfig.DEBUG).apply()
        }

    private companion object {
        const val KEY_DEMO = "demo_mode"
    }
}
