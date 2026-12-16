package com.hexl.chery.watch.data

import android.content.Context
import org.json.JSONObject

data class WatchCache(
    val vehicle: WatchVehicle,
    val overview: WatchOverview,
    val savedAt: Long
)

/** 最近一次成功车况的本地缓存：手表断网或冷启动时先展示上次数据，再静默刷新。 */
class WatchCacheStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("watch_cache", Context.MODE_PRIVATE)

    fun load(): WatchCache? {
        val raw = prefs.getString(KEY_CACHE, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val vehicle = json.optJSONObject("vehicle")?.let(WatchVehicle::from) ?: return null
            val overview = WatchOverview.fromJson(json.optString("overview")) ?: return null
            WatchCache(vehicle, overview, json.optLong("savedAt"))
        }.getOrNull()
    }

    fun save(vehicle: WatchVehicle, overview: WatchOverview, savedAt: Long = System.currentTimeMillis()) {
        val json = JSONObject()
            .put("vehicle", vehicle.toJson())
            .put("overview", overview.toJson().toString())
            .put("savedAt", savedAt)
        prefs.edit().putString(KEY_CACHE, json.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_CACHE).apply()
    }

    private companion object {
        const val KEY_CACHE = "last_overview"
    }
}
