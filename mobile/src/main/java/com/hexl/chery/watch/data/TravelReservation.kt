package com.hexl.chery.watch.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * 预约出行（车端「预约备车」）的本地设定：
 * 出发时间、重复星期、空调温度、主驾座椅加热/通风与前除霜。
 *
 * 说明：字段和取值来自 SDK 控制目录 `vehicle_standby_reservation`（`/asc/v3/vc/easy/travel`）。
 * 该接口未做真车实发验证，保存前会提示用户仅按车端实际支持情况生效。
 */
data class TravelReservation(
    val hour: Int = 7,
    val minute: Int = 30,
    /** 重复星期：1=周一 … 7=周日；空列表表示仅执行一次。 */
    val cycle: List<Int> = (1..7).toList(),
    val airOn: Boolean = true,
    val temperature: Int = 25,
    /** 主驾座椅模式；档位为 0 时表示关闭。 */
    val seatMode: SeatMode = SeatMode.HEAT,
    val seatLevel: Int = 0,
    val frontDefrost: Boolean = false
) {
    fun normalized(): TravelReservation = copy(
        hour = hour.coerceIn(0, 23),
        minute = minute.coerceIn(0, 59),
        cycle = cycle.filter { it in 1..7 }.distinct().sorted(),
        temperature = temperature.coerceIn(16, 32),
        seatLevel = seatLevel.coerceIn(0, 3)
    )

    val timeLabel: String
        get() = String.format(Locale.ROOT, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    val cycleLabel: String
        get() {
            val days = cycle.filter { it in 1..7 }.distinct().sorted()
            return when {
                days.isEmpty() -> "仅一次"
                days == (1..7).toList() -> "每天"
                else -> days.joinToString("、") { "周${WEEKDAY_LABELS[it - 1]}" }
            }
        }

    /** 除出发时间外的功能摘要，用于预约列表卡片。 */
    val featuresLabel: String
        get() = buildList {
            add(if (airOn) "空调 ${temperature.coerceIn(16, 32)}℃" else "空调关闭")
            if (seatLevel > 0) {
                add("主驾座椅${seatMode.label} ${seatLevel}档")
            }
            if (frontDefrost) add("前除霜")
        }.joinToString(" · ").ifEmpty { "仅预约时间" }

    /** 弹层底部与快捷入口共用的摘要文案。 */
    fun summary(): String = buildList {
        add("$cycleLabel $timeLabel")
        add(if (airOn) "空调 ${temperature.coerceIn(16, 32)}℃" else "空调关闭")
        if (seatLevel > 0) {
            add("主驾座椅${seatMode.label} ${seatLevel}档")
        }
        if (frontDefrost) add("前除霜")
    }.joinToString(" · ")

    /**
     * 转成 NTSP `vehicle_standby_reservation` 的 wire 参数：
     * - `type` 固定为 "1"，由 SDK 控制目录自动补齐；
     * - `prepareCarSwitch` = "1" 表示开启预约；
     * - `startTime` 为 24 小时制紧凑时间 `HHmm`（如 `0730`，带冒号会被服务端判为非计划日期）；
     * - `code` 为服务端必填的备车编号，固定传 "1"；
     * - 空调 `airControlType=1`、`airType=0`、`temperature` 为字符串；
     * - 座椅加热与通风互斥，开启一侧时另一侧显式置 0；
     * - `cycle` 为重复星期（服务端要求非空）。
     */
    fun toParams(): JSONObject {
        val safe = normalized()
        val params = JSONObject()
            .put("prepareCarSwitch", "1")
            .put("startTime", String.format(Locale.ROOT, "%02d%02d", safe.hour, safe.minute))
            .put("code", "1")
            .put("cycle", JSONArray(safe.cycle.ifEmpty { (1..7).toList() }))
        if (safe.airOn) {
            params.put("airControlType", 1)
            params.put("airType", 0)
            params.put("temperature", safe.temperature.toString())
        }
        if (safe.seatLevel > 0) {
            if (safe.seatMode == SeatMode.HEAT) {
                params.put("mSeatHeating", safe.seatLevel)
                params.put("mSeatAiry", 0)
            } else {
                params.put("mSeatAiry", safe.seatLevel)
                params.put("mSeatHeating", 0)
            }
        }
        if (safe.frontDefrost) {
            params.put("frontDefrosting", 1)
        }
        return params
    }

    fun toJson(): JSONObject = JSONObject()
        .put("hour", hour)
        .put("minute", minute)
        .put("cycle", JSONArray(cycle))
        .put("airOn", airOn)
        .put("temperature", temperature)
        .put("seatMode", seatMode.name)
        .put("seatLevel", seatLevel)
        .put("frontDefrost", frontDefrost)

    companion object {
        val WEEKDAY_LABELS = listOf("一", "二", "三", "四", "五", "六", "日")

        fun fromJson(raw: String): TravelReservation? = runCatching {
            val obj = JSONObject(raw)
            val days = obj.optJSONArray("cycle")
            val cycle = if (days == null) emptyList() else (0 until days.length())
                .mapNotNull { days.optInt(it).takeIf { day -> day in 1..7 } }
            TravelReservation(
                hour = obj.optInt("hour", 7),
                minute = obj.optInt("minute", 30),
                cycle = cycle.distinct().sorted(),
                airOn = obj.optBoolean("airOn", true),
                temperature = obj.optInt("temperature", 25),
                seatMode = runCatching { SeatMode.valueOf(obj.optString("seatMode")) }
                    .getOrDefault(SeatMode.HEAT),
                seatLevel = obj.optInt("seatLevel", 0),
                frontDefrost = obj.optBoolean("frontDefrost", false)
            ).normalized()
        }.getOrNull()
    }
}

/** 保存预约出行列表与最近一次设定；按车辆 VIN 分开存储，首次使用时迁移旧版单条记录。 */
class TravelReservationStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun plans(vin: String?): List<TravelReservation> {
        val key = plansKey(vin)
        prefs.getString(key, null)?.let { raw ->
            return runCatching {
                val array = JSONArray(raw)
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { TravelReservation.fromJson(it.toString()) }
                }
            }.getOrDefault(emptyList())
        }
        val legacy = load() ?: return emptyList()
        val migrated = listOf(legacy)
        savePlans(vin, migrated)
        return migrated
    }

    fun savePlans(vin: String?, plans: List<TravelReservation>) {
        val array = JSONArray()
        plans.forEach { array.put(it.normalized().toJson()) }
        prefs.edit().putString(plansKey(vin), array.toString()).apply()
    }

    /** 最近一次成功保存的设定，用作下次打开弹层时的默认值。 */
    fun load(): TravelReservation? =
        prefs.getString(KEY_LAST, null)?.let(TravelReservation::fromJson)

    fun save(reservation: TravelReservation) {
        prefs.edit().putString(KEY_LAST, reservation.normalized().toJson().toString()).apply()
    }

    private fun plansKey(vin: String?): String = "plans_${vin?.takeIf { it.isNotBlank() } ?: "default"}"

    private companion object {
        const val PREFS_NAME = "travel_reservation"
        const val KEY_LAST = "last"
    }
}
