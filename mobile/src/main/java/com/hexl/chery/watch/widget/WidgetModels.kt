package com.hexl.chery.watch.widget

import com.hexl.chery.watch.R
import com.hexl.chery.watch.data.RangeMode
import com.hexl.chery.watch.data.VehicleOverview

/** 五种桌面小组件：尺寸与用途和「添加到桌面」列表一致。 */
enum class WidgetKind(
    val key: String,
    val sizeLabel: String,
    val subtitle: String,
    val title: String,
    val maxActions: Int,
    val layoutRes: Int,
    val infoRes: Int
) {
    CONDITION_4X2("4x2", "4×2", "车况", "4×2 车况", 4, R.layout.widget_condition_4x2, R.xml.widget_info_4x2),
    STATUS_4X1("4x1", "4×1", "状态条", "4×1 状态条", 0, R.layout.widget_status_4x1, R.xml.widget_info_4x1),
    GRID_2X2("2x2", "2×2", "四宫格", "2×2 四宫格", 4, R.layout.widget_grid_2x2, R.xml.widget_info_2x2),
    ACTIONS_2X1("2x1", "2×1", "动作条", "2×1 动作条", 3, R.layout.widget_actions_2x1, R.xml.widget_info_2x1),
    QUICK_1X1("1x1", "1×1", "快捷", "1×1 快捷", 1, R.layout.widget_quick_1x1, R.xml.widget_info_1x1);

    /** 配置页副标题，例如「捷途车联车况 · 4×2」。 */
    val configSubtitle: String
        get() = "捷途车联${subtitle} · $sizeLabel"

    companion object {
        /** 桌面可添加的尺寸。 */
        val desktopKinds: List<WidgetKind> get() = entries

        fun fromKey(key: String?): WidgetKind? = entries.firstOrNull { it.key == key }
    }
}

/** 小组件可绑定的动作。车控语义与首页一致，参数取默认值或按快照状态切换。 */
enum class WidgetAction(
    val key: String,
    val label: String,
    val icon: String
) {
    LOCK("lock", "锁车", "lock"),
    UNLOCK("unlock", "解锁", "unlock"),
    AIR("air", "空调", "ac"),
    TAILGATE("tailgate", "尾门", "tailgate"),
    WINDOW_CLOSE("window_close", "关窗", "window"),
    WINDOW_OPEN("window_open", "车窗", "window"),
    FIND_CAR("find_car", "寻车", "horn"),
    DEFROST("defrost", "前除霜", "defrost"),
    SEAT_HEAT("seat_heat", "座椅加热", "seat"),
    SEAT_AIRY("seat_airy", "座椅通风", "seat"),
    SENTINEL("sentinel", "哨兵", "sentinel"),
    SUNROOF("sunroof", "天窗", "sunroof");

    companion object {
        fun fromKey(key: String?): WidgetAction? = entries.firstOrNull { it.key == key }
    }
}

/** 外观风格：默认瓷白浅色，可切换墨黑深色。 */
enum class WidgetStyle(val key: String, val label: String) {
    PORCELAIN_LIGHT("light", "瓷白 · 浅色"),
    INK_DARK("dark", "墨黑 · 深色");

    companion object {
        fun fromKey(key: String?): WidgetStyle =
            entries.firstOrNull { it.key == key } ?: PORCELAIN_LIGHT
    }
}

/** 单个小组件实例的配置：类型、显示的动作顺序与外观。 */
data class WidgetConfig(
    val appWidgetId: Int,
    val kind: WidgetKind,
    val actions: List<WidgetAction>,
    val style: WidgetStyle = WidgetStyle.PORCELAIN_LIGHT
) {
    /** 按当前尺寸的动作上限截断。 */
    fun normalized(): WidgetConfig = copy(actions = actions.distinct().take(kind.maxActions))

    fun toJson(): String = org.json.JSONObject()
        .put("id", appWidgetId)
        .put("kind", kind.key)
        .put("actions", org.json.JSONArray(actions.map { it.key }))
        .put("style", style.key)
        .toString()

    companion object {
        fun default(appWidgetId: Int, kind: WidgetKind): WidgetConfig =
            WidgetConfig(appWidgetId, kind, defaultActions(kind))

        fun defaultActions(kind: WidgetKind): List<WidgetAction> = when (kind) {
            WidgetKind.CONDITION_4X2 -> listOf(
                WidgetAction.LOCK, WidgetAction.UNLOCK, WidgetAction.AIR, WidgetAction.TAILGATE
            )

            WidgetKind.STATUS_4X1 -> emptyList()
            WidgetKind.GRID_2X2 -> listOf(
                WidgetAction.LOCK, WidgetAction.AIR, WidgetAction.TAILGATE, WidgetAction.FIND_CAR
            )

            WidgetKind.ACTIONS_2X1 -> listOf(
                WidgetAction.LOCK, WidgetAction.UNLOCK, WidgetAction.AIR
            )

            WidgetKind.QUICK_1X1 -> listOf(WidgetAction.LOCK)
        }

        fun fromJson(value: String, fallbackKind: WidgetKind? = null): WidgetConfig? = runCatching {
            val obj = org.json.JSONObject(value)
            val id = obj.optInt("id", -1)
            val kind = WidgetKind.fromKey(obj.optString("kind")) ?: fallbackKind ?: return null
            val array = obj.optJSONArray("actions")
            val actions = if (array == null) {
                defaultActions(kind)
            } else {
                (0 until array.length()).mapNotNull { WidgetAction.fromKey(array.optString(it)) }
            }
            WidgetConfig(
                appWidgetId = id,
                kind = kind,
                actions = if (array == null) actions else actions.distinct().take(kind.maxActions),
                style = WidgetStyle.fromKey(obj.optString("style"))
            )
        }.getOrNull()
    }
}

/** 桌面小组件缓存的车况快照：由应用刷新车况或桌面直控完成后写入。 */
data class WidgetSnapshot(
    val vin: String = "",
    val vehicleName: String = "",
    val plate: String = "",
    val rangeKm: Double? = null,
    /** rangeKm 是否来自 CLTC 标称口径（用于小组件文案）。 */
    val rangeIsCltc: Boolean = false,
    val energyPercent: Double? = null,
    val isEnergyBattery: Boolean = true,
    val doorLocked: Boolean? = null,
    val online: Boolean? = null,
    val windowsClosed: Boolean? = null,
    val tailgateClosed: Boolean? = null,
    val airOn: Boolean? = null,
    val seatHeatLevel: Int? = null,
    val seatAiryLevel: Int? = null,
    val sunroofOpen: Boolean? = null,
    val sentinelOn: Boolean? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val displayName: String get() = vehicleName.takeIf { it.isNotBlank() } ?: "我的爱车"

    val statusText: String
        get() {
            val base = when (doorLocked) {
                true -> "已锁车"
                false -> "已解锁"
                null -> "状态未知"
            }
            return base + if (online == true) " · 在线" else ""
        }

    fun toJson(): String = org.json.JSONObject().apply {
        put("vin", vin)
        put("vehicleName", vehicleName)
        put("plate", plate)
        putNullable("rangeKm", rangeKm)
        put("rangeIsCltc", rangeIsCltc)
        putNullable("energyPercent", energyPercent)
        put("isEnergyBattery", isEnergyBattery)
        putNullable("doorLocked", doorLocked)
        putNullable("online", online)
        putNullable("windowsClosed", windowsClosed)
        putNullable("tailgateClosed", tailgateClosed)
        putNullable("airOn", airOn)
        putNullable("seatHeatLevel", seatHeatLevel)
        putNullable("seatAiryLevel", seatAiryLevel)
        putNullable("sunroofOpen", sunroofOpen)
        putNullable("sentinelOn", sentinelOn)
        put("updatedAt", updatedAt)
    }.toString()

    companion object {
        fun fromOverview(
            vin: String,
            vehicleName: String,
            plate: String,
            overview: VehicleOverview,
            rangeMode: RangeMode = RangeMode.DYNAMIC
        ): WidgetSnapshot {
            val useCltc = rangeMode == RangeMode.CLTC && overview.rangeCltcKm != null
            return WidgetSnapshot(
                vin = vin,
                vehicleName = vehicleName,
                plate = plate,
                rangeKm = if (useCltc) overview.rangeCltcKm else overview.rangeKm,
                rangeIsCltc = useCltc,
                energyPercent = overview.energyPercent,
                isEnergyBattery = overview.isEnergyBattery,
                doorLocked = overview.doorLocked,
                online = overview.online,
                windowsClosed = overview.windowsClosed,
                tailgateClosed = overview.tailgateClosed,
                airOn = overview.airOn,
                seatHeatLevel = overview.seatHeatLevel,
                seatAiryLevel = overview.seatAiryLevel,
                sunroofOpen = overview.sunroofOpen,
                sentinelOn = overview.sentinelOn
            )
        }

        fun fromJson(value: String?): WidgetSnapshot? {
            if (value.isNullOrBlank()) return null
            return runCatching {
                val obj = org.json.JSONObject(value)
                WidgetSnapshot(
                    vin = obj.optString("vin"),
                    vehicleName = obj.optString("vehicleName"),
                    plate = obj.optString("plate"),
                    rangeKm = obj.optDoubleOrNull("rangeKm"),
                    rangeIsCltc = obj.optBoolean("rangeIsCltc", false),
                    energyPercent = obj.optDoubleOrNull("energyPercent"),
                    isEnergyBattery = obj.optBoolean("isEnergyBattery", true),
                    doorLocked = obj.optBooleanOrNull("doorLocked"),
                    online = obj.optBooleanOrNull("online"),
                    windowsClosed = obj.optBooleanOrNull("windowsClosed"),
                    tailgateClosed = obj.optBooleanOrNull("tailgateClosed"),
                    airOn = obj.optBooleanOrNull("airOn"),
                    seatHeatLevel = obj.optIntOrNull("seatHeatLevel"),
                    seatAiryLevel = obj.optIntOrNull("seatAiryLevel"),
                    sunroofOpen = obj.optBooleanOrNull("sunroofOpen"),
                    sentinelOn = obj.optBooleanOrNull("sentinelOn"),
                    updatedAt = obj.optLong("updatedAt")
                )
            }.getOrNull()
        }
    }
}

private fun org.json.JSONObject.putNullable(key: String, value: Any?) {
    put(key, value ?: org.json.JSONObject.NULL)
}

private fun org.json.JSONObject.optDoubleOrNull(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key).takeUnless { it.isNaN() }

private fun org.json.JSONObject.optIntOrNull(key: String): Int? =
    if (!has(key) || isNull(key)) null else optInt(key)

private fun org.json.JSONObject.optBooleanOrNull(key: String): Boolean? =
    if (!has(key) || isNull(key)) null else optBoolean(key)
