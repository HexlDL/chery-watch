package com.hexl.chery.watch.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 一条车控操作记录，用于首页消息中心。 */
data class CommandLogEntry(
    /** 记录时间（毫秒），同时作为排序与分组依据。 */
    val at: Long,
    val action: String,
    val status: String,
    val detail: String = "",
    val ticket: String = ""
) {
    val statusLabel: String get() = commandStatusLabel(status)
    val succeeded: Boolean get() = status == "success"
}

/** 指令状态中文化：界面与消息中心都不再出现 success / failed 这类英文。 */
fun commandStatusLabel(status: String): String = when (status) {
    "success" -> "成功"
    "failed" -> "失败"
    "pending", "intermediate" -> "处理中"
    "requires_vehicle_confirmation" -> "待车端确认"
    "未确认" -> "未确认"
    else -> "未完成"
}

/** 车控操作记录本地存储：SharedPreferences + JSON，最多保留 100 条，新的在前。 */
class CommandLogStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("command_log", Context.MODE_PRIVATE)

    fun load(): List<CommandLogEntry> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { item ->
                    CommandLogEntry(
                        at = item.optLong("at"),
                        action = item.optString("action"),
                        status = item.optString("status"),
                        detail = item.optString("detail"),
                        ticket = item.optString("ticket")
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /** 追加一条记录并落盘，返回最新列表（用于直接刷新界面）。 */
    fun append(entry: CommandLogEntry): List<CommandLogEntry> {
        val merged = (listOf(entry) + load()).take(MAX)
        val array = JSONArray()
        merged.forEach { item ->
            array.put(
                JSONObject()
                    .put("at", item.at)
                    .put("action", item.action)
                    .put("status", item.status)
                    .put("detail", item.detail)
                    .put("ticket", item.ticket)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
        return merged
    }

    fun clear(): List<CommandLogEntry> {
        prefs.edit().remove(KEY).apply()
        return emptyList()
    }

    private companion object {
        const val KEY = "entries"
        const val MAX = 100
    }
}
