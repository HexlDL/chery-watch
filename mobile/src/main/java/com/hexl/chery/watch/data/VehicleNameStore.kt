package com.hexl.chery.watch.data

import android.content.Context

/** 车辆自定义名称本地存储：按 VIN 保存，留空即恢复默认名称。 */
class VehicleNameStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun all(): Map<String, String> = prefs.all.mapNotNull { (vin, value) ->
        val name = (value as? String)?.trim()?.takeIf { it.isNotEmpty() }
        if (name != null) vin to name else null
    }.toMap()

    fun nameFor(vin: String): String? =
        prefs.getString(vin, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun save(vin: String, name: String) {
        val trimmed = name.trim().take(MAX_LENGTH)
        if (trimmed.isEmpty()) {
            prefs.edit().remove(vin).apply()
        } else {
            prefs.edit().putString(vin, trimmed).apply()
        }
    }

    private companion object {
        const val PREFS_NAME = "vehicle_names"
        const val MAX_LENGTH = 16
    }
}
