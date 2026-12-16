package com.hexl.chery.watch.data

import org.json.JSONObject
import kotlin.math.roundToInt

/** 手表端只需要一台车的最少信息。 */
data class WatchVehicle(
    val vin: String,
    val name: String,
    val plate: String = ""
) {
    val displayName: String get() = name.ifBlank { "我的爱车" }

    fun toJson(): JSONObject = JSONObject()
        .put("vin", vin)
        .put("name", name)
        .put("plate", plate)

    companion object {
        fun from(value: JSONObject): WatchVehicle = WatchVehicle(
            vin = value.optString("vin"),
            name = value.optString("name").ifBlank { "我的爱车" },
            plate = value.optString("plate")
        )

        fun fromJson(value: String): WatchVehicle? = runCatching {
            from(JSONObject(value))
        }.getOrNull()
    }
}

/**
 * 手表首页概览：只保留电量、续航和四类基础车控状态。
 * 字段来自真实车况，解析不到时为 null，界面显示中性的“未知/--”，不猜测状态。
 */
data class WatchOverview(
    val batteryPercent: Double? = null,
    val rangeKm: Double? = null,
    /** 是否按电量口径展示（纯电为 true）。 */
    val isBattery: Boolean = true,
    val airOn: Boolean? = null,
    val airTargetTemp: Double? = null,
    val tailgateClosed: Boolean? = null,
    val doorLocked: Boolean? = null,
    val windowsClosed: Boolean? = null,
    val online: Boolean? = null
) {
    val batteryInt: Int? get() = batteryPercent?.roundToInt()?.coerceIn(0, 100)
    val rangeInt: Int? get() = rangeKm?.roundToInt()
    val airTempInt: Int? get() = airTargetTemp?.roundToInt()?.coerceIn(16, 32)

    fun toJson(): JSONObject = JSONObject()
        .put("batteryPercent", batteryPercent ?: JSONObject.NULL)
        .put("rangeKm", rangeKm ?: JSONObject.NULL)
        .put("isBattery", isBattery)
        .put("airOn", airOn ?: JSONObject.NULL)
        .put("airTargetTemp", airTargetTemp ?: JSONObject.NULL)
        .put("tailgateClosed", tailgateClosed ?: JSONObject.NULL)
        .put("doorLocked", doorLocked ?: JSONObject.NULL)
        .put("windowsClosed", windowsClosed ?: JSONObject.NULL)
        .put("online", online ?: JSONObject.NULL)

    companion object {
        private fun JSONObject.boolOrNull(key: String): Boolean? = when {
            !has(key) || isNull(key) -> null
            else -> optBoolean(key)
        }

        private fun JSONObject.doubleOrNull(key: String): Double? = when {
            !has(key) || isNull(key) -> null
            else -> optDouble(key).takeIf { it.isFinite() }
        }

        fun fromJson(value: String): WatchOverview? = runCatching {
            val json = JSONObject(value)
            WatchOverview(
                batteryPercent = json.doubleOrNull("batteryPercent"),
                rangeKm = json.doubleOrNull("rangeKm"),
                isBattery = json.optBoolean("isBattery", true),
                airOn = json.boolOrNull("airOn"),
                airTargetTemp = json.doubleOrNull("airTargetTemp"),
                tailgateClosed = json.boolOrNull("tailgateClosed"),
                doorLocked = json.boolOrNull("doorLocked"),
                windowsClosed = json.boolOrNull("windowsClosed"),
                online = json.boolOrNull("online")
            )
        }.getOrNull()
    }
}

enum class WatchAction(
    val label: String,
    val successText: String,
    val requiresConfirm: Boolean,
    val confirmTitle: String = "",
    val confirmSubtitle: String = ""
) {
    LOCK("锁车", "已锁车", false),
    UNLOCK(
        "解锁车辆", "已解锁", true,
        confirmTitle = "解锁车辆？",
        confirmSubtitle = "解锁后车门可被打开，请确认安全"
    ),
    TAILGATE_OPEN(
        "打开尾门", "尾门已打开", true,
        confirmTitle = "打开尾门？",
        confirmSubtitle = "请确认车辆后方无人或障碍物"
    ),
    TAILGATE_CLOSE(
        "关闭尾门", "尾门已关闭", true,
        confirmTitle = "关闭尾门？",
        confirmSubtitle = "请确认尾门下方无人或障碍物"
    ),
    WINDOW_CLOSE("关闭车窗", "车窗已关闭", false),
    WINDOW_OPEN(
        "打开车窗", "车窗已打开", true,
        confirmTitle = "打开车窗？",
        confirmSubtitle = "请确认车内物品安全，避免雨水进入"
    ),
    FLASH_HORN("闪灯鸣笛", "已闪灯鸣笛", false)
}

/** 车控回执。提交后只等一次，不自动重发。 */
data class CommandOutcome(
    val status: String,
    val detail: String
) {
    val succeeded: Boolean get() = status == "success"
    val uncertain: Boolean get() = status == "未确认" || status == "uncertain" || status == "timeout"

    val statusLabel: String
        get() = when (status.lowercase()) {
            "success" -> "成功"
            "pending", "processing" -> "处理中"
            "failed", "fail" -> "失败"
            "未确认", "uncertain", "timeout" -> "未确认"
            else -> status.ifBlank { "未知" }
        }
}

/** 把界面文案和协议细节集中在一处，避免 UI 直接念英文状态。 */
object WatchText {
    fun airActionLabel(overview: WatchOverview?, draftTemp: Int): String {
        val on = overview?.airOn == true
        val currentTemp = overview?.airTempInt
        return when {
            !on -> "开启空调"
            currentTemp != draftTemp -> "设为 $draftTemp℃"
            else -> "关闭空调"
        }
    }

    fun airSuccessText(overview: WatchOverview?, draftTemp: Int): String {
        val on = overview?.airOn == true
        val currentTemp = overview?.airTempInt
        return when {
            !on -> "空调已开启 · $draftTemp℃"
            currentTemp != draftTemp -> "空调已设为 $draftTemp℃"
            else -> "空调已关闭"
        }
    }

    fun airShouldTurnOn(overview: WatchOverview?, draftTemp: Int): Boolean {
        val on = overview?.airOn == true
        return !(on && overview?.airTempInt == draftTemp)
    }

    fun lockAction(locked: Boolean?): WatchAction? = when (locked) {
        true -> WatchAction.UNLOCK
        false -> WatchAction.LOCK
        null -> null
    }

    fun lockStateLabel(locked: Boolean?): String = when (locked) {
        true -> "已锁车"
        false -> "已解锁"
        null -> "状态未知"
    }

    /** 已关窗时点击开窗、已开窗或未知时点击关窗，与手机端“避免误开”的规则一致。 */
    fun windowAction(windowsClosed: Boolean?): WatchAction =
        if (windowsClosed == true) WatchAction.WINDOW_OPEN else WatchAction.WINDOW_CLOSE

    fun windowStateLabel(windowsClosed: Boolean?): String = when (windowsClosed) {
        true -> "全部已关闭"
        false -> "有车窗未关"
        null -> "状态未知"
    }

    fun tailgateAction(tailgateClosed: Boolean?): WatchAction =
        if (tailgateClosed == false) WatchAction.TAILGATE_CLOSE else WatchAction.TAILGATE_OPEN

    fun tailgateButtonState(tailgateClosed: Boolean?): String = when (tailgateClosed) {
        true -> "尾门已关"
        false -> "尾门已开"
        null -> "点击打开"
    }

    fun airButtonState(airOn: Boolean?, temp: Int?): String = when (airOn) {
        true -> "已开启" + (temp?.let { " · $it℃" } ?: "")
        false -> "已关闭"
        null -> "点击开启"
    }
}
