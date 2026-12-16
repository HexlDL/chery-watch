package com.hexl.chery.watch.data

import android.content.Context

/** 首页续航显示口径：综合（动态剩余续航）或 CLTC 标称续航。 */
enum class RangeMode(val key: String, val label: String) {
    DYNAMIC("dynamic", "综合"),
    CLTC("cltc", "CLTC");

    companion object {
        fun fromKey(key: String?): RangeMode =
            entries.firstOrNull { it.key == key } ?: DYNAMIC
    }
}

/** 续航口径本地存储：切换后重启仍保持。 */
class RangeModeStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): RangeMode = RangeMode.fromKey(prefs.getString(KEY_MODE, null))

    fun save(mode: RangeMode) {
        prefs.edit().putString(KEY_MODE, mode.key).apply()
    }

    private companion object {
        const val PREFS_NAME = "range_mode"
        const val KEY_MODE = "mode"
    }
}
