package com.hexl.chery.watch.data

import android.content.Context
import android.util.Log
import io.github.cheryvehiclesdk.CheryClient
import io.github.cheryvehiclesdk.CheryException
import io.github.cheryvehiclesdk.Config
import io.github.cheryvehiclesdk.CommandResult
import io.github.cheryvehiclesdk.CommandTicket
import io.github.cheryvehiclesdk.Session
import io.github.cheryvehiclesdk.VehicleEnergy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class VehicleInfo(
    val vin: String,
    val name: String,
    val plate: String = "",
    val platformLabel: String,
    val raw: String
) {
    companion object {
        fun from(value: JSONObject): VehicleInfo {
            val platform = value.opt("platform")?.toString().orEmpty()
            val platformLabel = when (platform) {
                "0" -> "NTSP"
                "1" -> "DTSP"
                "2" -> "STSP"
                else -> "未知平台"
            }
            val name = listOf("carName", "vehicleName", "modelName", "nickName")
                .firstOrNull { !value.optString(it).isNullOrEmpty() }
                ?.let { value.optString(it) } ?: "未命名车辆"
            val plate = listOf("plateNo", "licensePlate", "carPlate", "plateNumber", "vehiclePlate")
                .firstOrNull { !value.optString(it).isNullOrEmpty() && value.optString(it) != "null" }
                ?.let { value.optString(it) }.orEmpty()
            return VehicleInfo(value.optString("vin"), name, plate, platformLabel, VehicleRepository.pretty(value))
        }
    }
}

/** 行程轨迹点，坐标保持服务端原值（lon, lat）。 */
data class TripPoint(val lon: Double, val lat: Double)

/**
 * 一段行程。服务端口径：mileage 为公里，runningTime（部分接口叫 distance）为分钟；
 * avgSpeedKmh 由本地用里程/时长计算，不直接使用服务端 avgSpeed。
 */
data class TripSegment(
    val startTime: String = "",
    val endTime: String = "",
    val mileageKm: Double? = null,
    val durationMinutes: Double? = null,
    val avgSpeedKmh: Double? = null,
    val maxSpeedKmh: Double? = null,
    val startLabel: String = "",
    val endLabel: String = "",
    val points: List<TripPoint> = emptyList()
)

/** 行程页数据：可查询日期、所选日期分段、最近一次行程。 */
data class TripsData(
    val days: List<String> = emptyList(),
    val selectedDate: String = "",
    val segments: List<TripSegment> = emptyList(),
    val recent: TripSegment? = null,
    val error: String? = null
) {
    val totalKm: Double get() = segments.sumOf { it.mileageKm ?: 0.0 }
    val totalMinutes: Double get() = segments.sumOf { it.durationMinutes ?: 0.0 }
}

data class CommandUiResult(val status: String, val detail: String, val ticket: String) {
    /** 中文状态，界面只用这个，避免把 success / failed 直接念给用户。 */
    val statusLabel: String get() = commandStatusLabel(status)
}

/** 首页车辆概览，字段均来自真实车况，解析不到时为 null（UI 显示 --）。 */
data class VehicleOverview(
    val rangeKm: Double? = null,
    /** CLTC 标称续航（满电口径，实测字段 comprehensiveMileageCltc）。 */
    val rangeCltcKm: Double? = null,
    val energyPercent: Double? = null,
    val isEnergyBattery: Boolean = true,
    /** 是否正在充电（实时车况 chargingFlag=1）；null 表示平台未给出。 */
    val charging: Boolean? = null,
    /** 充电枪是否连接（chargingGun=1）；null 表示平台未给出。 */
    val chargingGunConnected: Boolean? = null,
    /** 剩余充电时间（分钟），来自 remainingCharge；无效/未知时为 null。 */
    val chargingRemainingMinutes: Int? = null,
    /** 充电功率（kW）：优先 instRegenPower，缺失时由总电压×总电流估算。 */
    val chargingPowerKw: Double? = null,
    val chargingVoltageV: Double? = null,
    /** 充电电流绝对值（A）。 */
    val chargingCurrentA: Double? = null,
    /** 车况快照更新时间（HH:mm），来自服务端 time 字段。 */
    val updatedAt: String? = null,
    val odometerKm: Double? = null,
    val doorLocked: Boolean? = null,
    /** 四门车窗是否全部关闭；null 表示平台未给出或状态码未识别。 */
    val windowsClosed: Boolean? = null,
    /** 电动尾门是否关闭；null 表示平台未给出或状态码未识别。 */
    val tailgateClosed: Boolean? = null,
    /** 空调是否开启；null 表示平台未给出。 */
    val airOn: Boolean? = null,
    /** 空调设定温度（℃）。 */
    val airTargetTemp: Double? = null,
    /** 主驾座椅加热档位，0 为关闭，1..3 为档位。 */
    val seatHeatLevel: Int? = null,
    /** 主驾座椅通风档位，0 为关闭，1..3 为档位。 */
    val seatAiryLevel: Int? = null,
    /** 天窗是否打开；null 表示平台未给出或状态码未识别。 */
    val sunroofOpen: Boolean? = null,
    /** 哨兵（安防）模式是否开启。 */
    val sentinelOn: Boolean? = null,
    /** 车内温度（℃）；平台未给出时为 null。 */
    val inCarTemp: Double? = null,
    /** 车辆定位坐标，用于按停车位置获取当天天气。 */
    val latitude: Double? = null,
    val longitude: Double? = null,
    val online: Boolean? = null
)

/** 单个轮胎读数；pressureBar 为 null 表示该轮无数据。 */
data class TyreInfo(val label: String, val pressureBar: Double? = null, val warning: Boolean? = null)

data class HomeData(val overview: VehicleOverview, val tyres: List<TyreInfo>)

enum class ControlAction(val label: String, val confirm: Boolean = false) {
    LOCK("锁车"),
    UNLOCK("解锁", true),
    WINDOW_CLOSE("关窗"),
    WINDOW_OPEN("开窗"),
    AIR_ON("开空调"),
    AIR_OFF("关空调"),
    ENGINE_START("远程启动"),
    ENGINE_STOP("熄火", true),
    TAILGATE_OPEN("开尾门", true),
    TAILGATE_CLOSE("关尾门", true),
    FLASH_HORN("闪灯鸣笛"),
    FRONT_DEFROST("前除霜"),
    SEAT_HEAT("座椅加热"),
    SEAT_HEAT_OFF("关闭座椅加热"),
    SEAT_AIRY("座椅通风"),
    SEAT_AIRY_OFF("关闭座椅通风"),
    SUNROOF_OPEN("打开天窗", true),
    SUNROOF_CLOSE("关闭天窗", true),
    SENTINEL_ON("开启哨兵", true),
    SENTINEL_OFF("关闭哨兵", true)
}

/** 座椅模式：加热与通风互斥，同一时间只允许一侧工作。 */
enum class SeatMode(val label: String) {
    HEAT("加热"),
    AIRY("通风")
}

/**
 * 车辆功能仓库。cherysdk 的方法是同步的，这里统一用协程切到 Dispatchers.IO。
 * 车控只提供显式动作；提交后等待一次回执，不自动重发。
 */
class VehicleRepository(
    private val client: CheryClient,
    private val context: Context? = null,
    private val store: SessionStore? = null,
    private val session: AuthSession? = null
) {

    /** 逆地理结果缓存，坐标保留 3 位小数。 */
    private val placeCache = HashMap<String, String?>()

    /** 车辆位置详细地址缓存，坐标保留 4 位小数。 */
    private val addressCache = HashMap<String, String?>()

    /**
     * 把 SDK 内部刷新后的令牌写回加密存储：accessToken 到期自动续期、
     * sdk_token 冷启动直接复用，避免每次都要重新输验证码。
     */
    /**
     * 所有 SDK 调用统一走这里：结束后把可能被刷新过的令牌回写存储。
     * 请求即使失败，刷新也可能已经发生过，所以放在 finally。
     */
    private suspend fun <T> io(block: suspend kotlinx.coroutines.CoroutineScope.() -> T): T =
        withContext(Dispatchers.IO) {
            try {
                block()
            } finally {
                syncSession()
            }
        }

    private fun syncSession() {
        val store = store ?: return
        val base = session ?: return
        runCatching {
            val exported = JSONObject(client.exportSession().toJson())
            val app = exported.optJSONObject("app") ?: return@runCatching
            val sdk = exported.optJSONObject("sdk") ?: JSONObject()
            val access = app.optString("accessToken")
            if (access.isEmpty()) return@runCatching
            val latest = base.copy(
                accessToken = access,
                sdkToken = sdk.optString("sdk_token"),
                appJson = app.toString(),
                sdkJson = sdk.toString()
            )
            // 只在与存储中的令牌不同时落盘，避免每次请求都写加密存储。
            val stored = store.currentSession()
            val changed = stored == null ||
                stored.accessToken != latest.accessToken ||
                stored.sdkToken != latest.sdkToken ||
                stored.appJson != latest.appJson ||
                stored.sdkJson != latest.sdkJson
            if (changed) {
                store.saveSession(latest)
                // 令牌续期后同步给手表，避免手表继续用旧 accessToken。
                context?.let { com.hexl.chery.watch.wearsync.WearSessionBridge.push(it, latest) }
            }
        }
    }

    /** 车辆列表：同一时刻多个页面同时刷新时合并成一次请求。 */
    suspend fun vehicles(): List<VehicleInfo> =
        vehicleFlight.run(VEHICLE_FLIGHT_KEY) {
            io { client.vehicles().map(VehicleInfo::from) }
        }

    /** 原始车况：MainViewModel 的 state 与 HomeViewModel 的 homeData 并发时共用一次请求。 */
    private suspend fun rawState(vin: String): JSONObject =
        stateFlight.run(vin) { io { client.state(vin) } }

    suspend fun state(vin: String): String {
        val state = rawState(vin)
        val energy = VehicleEnergy.fromState(state)
        return buildString {
            append("电量：").append(energy.batteryPercent?.let { "$it%" } ?: "未知")
            append("  续航：").append(energy.electricRange?.let { "$it km" } ?: "未知")
            append("\n\n")
            append(pretty(state))
        }
    }

    /** 首页数据：一次车况请求解析出概览与四轮胎压。 */
    suspend fun homeData(vin: String): HomeData {
        val raw = rawState(vin)
        return HomeData(overview = parseOverview(raw), tyres = parseTyres(raw))
    }

    suspend fun permissions(vin: String): String = io {
        pretty(client.permissions(vin))
    }

    /** 行程记录开关：读取车云当前行驶记录开关（switchState）。 */
    suspend fun tripRecordState(vin: String): Boolean = io {
        val raw = client.queryNtspVehicle(vin, "/asd/v1/vehicle/drive/record/state") as? JSONObject
            ?: throw CheryException("protocol")
        when (raw.opt("switchState")?.toString()) {
            "1" -> true
            "0" -> false
            else -> throw CheryException("protocol")
        }
    }

    /** 行程记录开关：1 开启、0 关闭当前行程记录。 */
    suspend fun setTripRecordEnabled(vin: String, enabled: Boolean) = io {
        client.setTripRecordSwitch(vin, enabled)
        Unit
    }

    /**
     * 行程数据，统一走 NTSP 只读白名单：
     * - 可查日期：asd/v1/vehicle/drive/record
     * - 某天分段：asd/v1/vehicle/drive/record/day，参数名是 day（传 date 会被服务端拒绝 A13105）
     * - 最近一次：asd/v1/vehicle/drive/record/last/detail
     * 老接口 vehicleTripRecord 只对 DTSP(platform=1) 开放。
     */
    suspend fun trips(vin: String, day: String? = null): TripsData = io {
        var error: String? = null
        val dates = try {
            tripDates(vin)
        } catch (e: Exception) {
            Log.d("VehicleRepo", "tripDates failed: ${e.message}")
            error = "行程日期加载失败：${friendlyError(e)}"
            emptyList()
        }
        val target = day?.takeIf { it.isNotEmpty() } ?: dates.maxOrNull().orEmpty()
        val segments = if (target.isEmpty()) {
            emptyList()
        } else {
            try {
                tripSegments(vin, target)
            } catch (e: Exception) {
                Log.d("VehicleRepo", "tripSegments($target) failed: ${e.message}")
                error = "当天行程加载失败：${friendlyError(e)}"
                emptyList()
            }
        }
        val recent = try {
            recentSegment(vin)
        } catch (e: Exception) {
            Log.d("VehicleRepo", "recentSegment failed: ${e.message}")
            null
        }
        TripsData(dates, target, segments, recent, error)
    }

    private fun tripDates(vin: String): List<String> {
        val raw = client.queryNtspVehicle(vin, "/asd/v1/vehicle/drive/record") as? JSONObject
            ?: return emptyList()
        val list = raw.optJSONArray("dataList") ?: return emptyList()
        return (0 until list.length())
            .mapNotNull { (list.opt(it) as? JSONObject)?.optString("date") }
            .filter { it.length == 10 }
            .sorted()
    }

    private fun tripSegments(vin: String, day: String): List<TripSegment> {
        val raw = client.queryNtspVehicle(
            vin,
            "/asd/v1/vehicle/drive/record/day",
            JSONObject().put("day", day)
        ) as? JSONObject ?: return emptyList()
        val list = raw.optJSONArray("dataList") ?: return emptyList()
        return (0 until list.length())
            .mapNotNull { list.opt(it) as? JSONObject }
            .map { parseSegment(it) }
            // 服务端偶尔给没有里程、时长、轨迹的空占位记录，直接丢掉，避免出现“0.0 km / 0 分钟”卡片。
            .filterNot {
                (it.mileageKm ?: 0.0) <= 0.0 &&
                    (it.durationMinutes ?: 0.0) <= 0.0 &&
                    it.points.isEmpty()
            }
            .sortedBy { it.startTime }
    }

    private fun recentSegment(vin: String): TripSegment? {
        val raw = client.queryNtspVehicle(
            vin,
            "/asd/v1/vehicle/drive/record/last/detail"
        ) as? JSONObject ?: return null
        return parseSegment(raw, mileageKey = "mileage", durationKey = "distance")
    }

    /**
     * 服务端字段口径：mileage 为公里，runningTime / distance 为分钟。
     * 均速由本地用里程和时长算出，避免依赖服务端未说明单位的 avgSpeed。
     */
    private fun parseSegment(
        raw: JSONObject,
        mileageKey: String = "mileage",
        durationKey: String = "runningTime"
    ): TripSegment {
        val points = parsePoints(raw.optJSONArray("points"))
        val km = readNumber(raw, mileageKey)
        val minutes = readNumber(raw, durationKey)
            ?: readNumber(raw, "runningTime")
            ?: readNumber(raw, "distance")
        val avg = if (km != null && minutes != null && minutes > 0) km * 60.0 / minutes else null
        return TripSegment(
            startTime = raw.optString("startTime").takeUnless { it == "null" }.orEmpty(),
            endTime = raw.optString("endTime").takeUnless { it == "null" }.orEmpty(),
            mileageKm = km,
            durationMinutes = minutes,
            avgSpeedKmh = avg,
            // 服务端 avgSpeed/maxSpeed 的数值约为 km/h 的 1/10（实测 avgSpeed*10≈本地计算均速），
            // 这里按同一比例还原成 km/h。
            maxSpeedKmh = readNumber(raw, "maxSpeed")?.times(10),
            startLabel = placeLabel(raw.optString("startPlace"))
                ?: coordLabel(raw.optString("startPlace"))
                ?: points.firstOrNull()?.let { placeLabel(it) ?: coordLabel(it) }.orEmpty(),
            endLabel = placeLabel(raw.optString("endPlace"))
                ?: coordLabel(raw.optString("endPlace"))
                ?: points.lastOrNull()?.let { placeLabel(it) ?: coordLabel(it) }.orEmpty(),
            points = points
        )
    }

    private fun parsePoints(array: JSONArray?): List<TripPoint> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val point = array.opt(index) as? JSONObject ?: return@mapNotNull null
            val lon = point.optString("lon").toDoubleOrNull() ?: return@mapNotNull null
            val lat = point.optString("lat").toDoubleOrNull() ?: return@mapNotNull null
            if (lon == 0.0 || lat == 0.0) null else TripPoint(lon, lat)
        }
    }

    /** "123.506761,41.839161" -> 经纬度；顺序为 lon,lat。 */
    private fun parseCoords(raw: String): Pair<Double, Double>? {
        val parts = raw.split(',')
        if (parts.size != 2) return null
        val first = parts[0].trim().toDoubleOrNull() ?: return null
        val second = parts[1].trim().toDoubleOrNull() ?: return null
        if (first == 0.0 || second == 0.0) return null
        // 坐标可能按 lon,lat 给；超过 90 的必然是经度
        return if (kotlin.math.abs(first) > 90) first to second else second to first
    }

    private fun coordLabel(raw: String): String? {
        val pair = parseCoords(raw) ?: return null
        return coordLabel(TripPoint(pair.first, pair.second))
    }

    private fun coordLabel(point: TripPoint): String =
        String.format(java.util.Locale.ROOT, "%.4f, %.4f", point.lon, point.lat)

    /** 车辆当前坐标的详细地址（省市区+道路+POI）；无网络或系统逆地理不可用时返回 null。 */
    suspend fun reverseAddress(lat: Double, lon: Double): String? = io {
        val ctx = context ?: return@io null
        val key = String.format(java.util.Locale.ROOT, "addr_%.4f,%.4f", lat, lon)
        if (addressCache.containsKey(key)) return@io addressCache[key]
        val label = try {
            val geocoder = android.location.Geocoder(ctx, java.util.Locale.CHINA)
            @Suppress("DEPRECATION")
            val address = geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
            address?.let { a ->
                listOfNotNull(
                    a.adminArea?.takeIf { it.isNotBlank() },
                    a.locality?.takeIf { it.isNotBlank() && it != a.adminArea },
                    a.subLocality?.takeIf { it.isNotBlank() && it != a.locality },
                    a.thoroughfare?.takeIf { it.isNotBlank() },
                    a.featureName?.takeIf { it.isNotBlank() && it != a.thoroughfare }
                ).distinct().joinToString("")
            }
        } catch (e: Exception) {
            Log.d("VehicleRepo", "reverseAddress failed: ${e.javaClass.simpleName}: ${e.message}")
            null
        }?.takeIf { it.isNotBlank() }
        addressCache[key] = label
        label
    }

    /** 逆地理到区/市级别；不可用时返回 null，由调用方回退到坐标。 */
    private fun placeLabel(raw: String): String? {
        val pair = parseCoords(raw) ?: return null
        return placeLabel(TripPoint(pair.first, pair.second))
    }

    private fun placeLabel(point: TripPoint): String? {
        val key = String.format(java.util.Locale.ROOT, "%.3f,%.3f", point.lon, point.lat)
        if (placeCache.containsKey(key)) return placeCache[key]
        val label = try {
            val ctx = context
            if (ctx == null) {
                null
            } else {
                val geocoder = android.location.Geocoder(ctx, java.util.Locale.CHINA)
                @Suppress("DEPRECATION")
                val address = geocoder.getFromLocation(point.lat, point.lon, 1)?.firstOrNull()
                address?.subLocality?.takeIf { it.isNotBlank() }
                    ?: address?.locality?.takeIf { it.isNotBlank() }
                    ?: address?.thoroughfare?.takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            Log.d("VehicleRepo", "geocode failed: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
        placeCache[key] = label
        return label
    }


    private fun round1(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString()
        else String.format(java.util.Locale.ROOT, "%.1f", value)

    suspend fun control(action: ControlAction, vin: String): CommandUiResult =
        io {
            val ticket = when (action) {
                ControlAction.LOCK -> client.lock(vin)
                ControlAction.UNLOCK -> client.unlock(vin, true)
                ControlAction.WINDOW_CLOSE -> client.controlWindows("close", vin)
                ControlAction.WINDOW_OPEN -> client.controlWindows("open", vin)
                ControlAction.AIR_ON -> airTicket(vin, true, DEFAULT_AIR_TEMP)
                ControlAction.AIR_OFF -> airTicket(vin, false, DEFAULT_AIR_TEMP)
                ControlAction.ENGINE_START -> client.startEngine(15, vin)
                ControlAction.ENGINE_STOP -> client.stopEngine(vin, true)
                ControlAction.TAILGATE_OPEN -> client.controlTailgate("open", vin, true)
                ControlAction.TAILGATE_CLOSE -> client.controlTailgate("close", vin, true)
                ControlAction.FLASH_HORN -> client.controls.findCar(
                    JSONObject().put("controlType", 3), vin, true
                )
                ControlAction.FRONT_DEFROST -> client.controls.frontWindshield(
                    JSONObject().put("frontWindshieldHeat", "1").put("times", 10), vin, true
                )
                ControlAction.SEAT_HEAT -> seatTicket(vin, SeatMode.HEAT, 1, DEFAULT_SEAT_MINUTES)
                ControlAction.SEAT_HEAT_OFF -> seatTicket(vin, SeatMode.HEAT, 0, DEFAULT_SEAT_MINUTES)
                ControlAction.SEAT_AIRY -> seatTicket(vin, SeatMode.AIRY, 1, DEFAULT_SEAT_MINUTES)
                ControlAction.SEAT_AIRY_OFF -> seatTicket(vin, SeatMode.AIRY, 0, DEFAULT_SEAT_MINUTES)
                ControlAction.SUNROOF_OPEN -> sunroofTicket(vin, true)
                ControlAction.SUNROOF_CLOSE -> sunroofTicket(vin, false)
                ControlAction.SENTINEL_ON -> sentinelTicket(vin, true)
                ControlAction.SENTINEL_OFF -> sentinelTicket(vin, false)
            }
            await(ticket)
        }

    /** 远程空调：temperature 按协议限制在 16..32℃。 */
    suspend fun controlAir(vin: String, on: Boolean, temperature: Int): CommandUiResult =
        io { await(airTicket(vin, on, temperature)) }

    /** 主驾座椅：mode 加热 / 通风，level 0 关闭、1..3 为档位；minutes 为持续时间。 */
    suspend fun controlSeat(
        vin: String,
        mode: SeatMode,
        level: Int,
        minutes: Int = DEFAULT_SEAT_MINUTES
    ): CommandUiResult = io { await(seatTicket(vin, mode, level, minutes)) }

    suspend fun controlSunroof(vin: String, open: Boolean): CommandUiResult =
        io { await(sunroofTicket(vin, open)) }

    suspend fun controlSentinel(vin: String, enable: Boolean): CommandUiResult =
        io { await(sentinelTicket(vin, enable)) }

    /** 车辆定位刷新：请求车端重新上报当前位置，只提交一次并等待回执。 */
    suspend fun refreshVehicleLocation(vin: String): CommandUiResult =
        io { await(client.controls.vehicleLocation(JSONObject(), vin, true)) }

    /**
     * 预约出行（车端「预约备车」）：提交一条定时备车计划，包含出发时间、重复日期、
     * 空调温度与座椅加热/通风等。只提交一次并等待回执，不自动重发。
     */
    suspend fun scheduleTravel(vin: String, reservation: TravelReservation): CommandUiResult =
        io {
            val ticket = client.controls.vehicleStandbyReservation(
                reservation.toParams(),
                vin,
                true
            )
            await(ticket)
        }

    private fun airTicket(vin: String, on: Boolean, temperature: Int) =
        if (on) {
            client.controls.air(
                JSONObject()
                    .put("airType", "0")
                    .put("airControlType", "1")
                    .put("temperature", temperature.coerceIn(16, 32).toString())
                    .put("times", "5"),
                vin,
                true
            )
        } else {
            client.controls.air(
                JSONObject().put("airType", "0").put("airControlType", "0"),
                vin,
                true
            )
        }

    /**
     * 座椅加热 / 通风共用一个指令体，两个字段互斥：
     * 下发一侧时把另一侧显式置 0，否则车端可能同时开着加热和通风。
     */
    private fun seatTicket(vin: String, mode: SeatMode, level: Int, minutes: Int): CommandTicket {
        val safe = level.coerceIn(0, 3).toString()
        val body = JSONObject().put("times", minutes.coerceIn(5, 30))
        when (mode) {
            // 只有开启一侧时才把另一侧归零；关闭时不动另一侧，避免误伤。
            SeatMode.HEAT -> {
                body.put("mSeatHeating", safe)
                if (level > 0) body.put("mSeatAiry", "0")
            }

            SeatMode.AIRY -> {
                body.put("mSeatAiry", safe)
                if (level > 0) body.put("mSeatHeating", "0")
            }
        }
        return client.controls.seat(body, vin, true)
    }

    private fun sunroofTicket(vin: String, open: Boolean) = client.controls.sunroof(
        JSONObject().put("skylightType", "0").put("controlType", if (open) "1" else "0"),
        vin,
        true
    )

    private fun sentinelTicket(vin: String, enable: Boolean) = client.controls.sentinelMode(
        JSONObject().put("controlType", if (enable) 1 else 0),
        vin,
        true
    )

    /** 提交后只等一次回执；超时/未确认按“未确认”返回，绝不自动重发。 */
    private fun await(ticket: CommandTicket): CommandUiResult = try {
        val result = client.waitForCommand(ticket, 20_000, 2_000)
        CommandUiResult(result.status, commandDetail(result), ticket.seq)
    } catch (e: CheryException) {
        if (e.kind in setOf("uncertain", "timeout")) {
            CommandUiResult(
                "未确认",
                "指令已提交，但未收到明确回执；请勿重复发送，请先核对车况",
                e.ticket?.seq ?: ticket.seq
            )
        } else {
            throw e
        }
    }

    companion object {
        /** 远程空调默认温度（协议允许 16..32℃）。 */
        const val DEFAULT_AIR_TEMP = 25

        /** 座椅加热默认持续时间（分钟）。 */
        const val DEFAULT_SEAT_MINUTES = 15

        /**
         * SDK 客户端按「账号 + 设备」在进程内共享：各页面各自 new 一个客户端时，
         * 会各自持有一份令牌并各自触发刷新，容易把对方的令牌刷废。
         */
        @Volatile
        private var sharedClient: CheryClient? = null

        @Volatile
        private var sharedClientKey: String? = null

        private const val VEHICLE_FLIGHT_KEY = "vehicles"

        /*
         * 并发合并：登录后首页与车辆页会同时创建，各自 init 都会拉车辆列表与车况。
         * 共享同一个 CheryClient 时，两路并发会被 SDK 内部同步锁串行化
         * （日志里的 Long monitor contention），还会白白多发一次请求。
         * 这里对进行中的同一请求只保留一个任务，所有调用方共享结果；
         * 请求结束后立即清空，不影响后续手动刷新。
         */
        private val vehicleFlight = SingleFlight<List<VehicleInfo>>()
        private val stateFlight = SingleFlight<JSONObject>()

        private class SingleFlight<T> {
            private val lock = Any()
            private var key: String? = null
            private var job: Deferred<T>? = null

            suspend fun run(key: String, block: suspend () -> T): T {
                val target = synchronized(lock) {
                    val running = job
                    if (running != null && running.isActive && this.key == key) {
                        running
                    } else {
                        CoroutineScope(Dispatchers.IO + SupervisorJob()).async { block() }.also { created ->
                            this.key = key
                            job = created
                            created.invokeOnCompletion {
                                synchronized(lock) {
                                    if (job === created) {
                                        job = null
                                        this.key = null
                                    }
                                }
                            }
                        }
                    }
                }
                return target.await()
            }

            fun reset() {
                synchronized(lock) {
                    key = null
                    job = null
                }
            }
        }

        @Synchronized
        fun create(context: Context, session: AuthSession): VehicleRepository {
            val appContext = context.applicationContext
            val key = "${session.phone}@${session.deviceId}"
            val current = sharedClient?.takeIf { sharedClientKey == key }
            if (current == null) resetFlights()
            val client = current
                ?: CheryClient(Config.bundled(appContext)).apply {
                    importSession(Session.fromJson(session.toCherySessionJson()))
                }.also {
                    sharedClient = it
                    sharedClientKey = key
                }
            return VehicleRepository(
                client = client,
                context = appContext,
                store = SessionStore(appContext),
                session = session
            )
        }

        @Synchronized
        fun releaseSharedClient() {
            sharedClient = null
            sharedClientKey = null
            resetFlights()
        }

        private fun resetFlights() {
            vehicleFlight.reset()
            stateFlight.reset()
        }

        fun friendlyError(error: Throwable): String = when (error) {
            is CheryException -> when (error.kind) {
                "authentication" -> "登录已失效，请重新登录"
                "unsupported" -> "当前车辆或平台不支持该功能"
                "uncertain", "timeout" -> "指令状态未确认，请勿重复发送"
                "network", "transport" -> "网络异常，请稍后重试"
                "business" -> when (error.code) {
                    // 车云明确拒绝：账号/车辆未开通该远程控制权限（如部分车型无前挡风玻璃加热）。
                    "A08980" -> "当前车辆或账号无此操作权限（A08980）"
                    "S0503" -> "车云系统繁忙，请稍后重试（S0503）"
                    else -> "SDK 错误（business）${error.code.takeIf { it.isNotEmpty() }?.let { "：$it" } ?: ""}"
                }
                else -> "SDK 错误（${error.kind}）${error.code.takeIf { it.isNotEmpty() }?.let { "：$it" } ?: ""}"
            }

            else -> error.message?.takeIf { it.isNotBlank() } ?: "未知错误"
        }

        /**
         * 续航解析：多字段回退时优先取正值，避免被占位的 0（如纯电车的 mileageSurplus=0）
         * 截断；全部为 0 时才按 0 返回。
         */
        private fun readRange(obj: JSONObject, keys: Array<String>): Double? {
            var zero: Double? = null
            for (key in keys) {
                val n = readNumber(obj, key) ?: continue
                if (n > 0.0) return n
                if (zero == null) zero = n
            }
            return zero
        }

        private fun readNumber(obj: JSONObject, vararg keys: String): Double? {
            for (key in keys) {
                if (!obj.has(key) || obj.isNull(key)) continue
                val n = when (val v = obj.opt(key)) {
                    is Number -> v.toDouble()
                    is String -> v.toDoubleOrNull()
                    else -> null
                } ?: continue
                if (n.isFinite() && n >= 0) return n
            }
            return null
        }

        /** 允许负值（气温、经纬度等），范围由调用方判断。 */
        private fun readSigned(obj: JSONObject, vararg keys: String): Double? {
            for (key in keys) {
                if (!obj.has(key) || obj.isNull(key)) continue
                val n = when (val v = obj.opt(key)) {
                    is Number -> v.toDouble()
                    is String -> v.toDoubleOrNull()
                    else -> null
                } ?: continue
                if (n.isFinite()) return n
            }
            return null
        }

        private fun parseOverview(raw: JSONObject): VehicleOverview {
            val battery = readNumber(raw, "electricitySurplus", "battery_percent", "soc")
            val fuel = readNumber(raw, "oilSurplus", "fuel_percent")
            val energy = battery ?: fuel
            val locked = when (raw.opt("door_lock")?.toString()) {
                "locked" -> true
                "unlocked" -> false
                else -> when (raw.optString("doorLock")) {
                    "0" -> true
                    "1" -> false
                    else -> null
                }
            }
            val online = when (val v = raw.opt("online")) {
                is Boolean -> v
                is Number -> v.toInt() == 1
                is String -> v == "1" || v.equals("true", true)
                else -> null
            }
            // 实测本车（NTSP）四门车窗关闭时为 2，尾门关闭时 liftgateOperateState=2。
            // 各平台码值不统一，未识别的码返回 null，界面显示中性的“车窗 / 尾门”。
            val windowCodes = listOf(
                "frontLeftWindowState", "leftFrontWindowState",
                "frontRightWindowState", "rightFrontWindowState",
                "backLeftWindowState", "leftRearWindowState",
                "backRightWindowState", "rightRearWindowState"
            ).mapNotNull { readCode(raw, it) }
            val windowsClosed = when {
                windowCodes.isEmpty() -> null
                windowCodes.all { it == 2 } -> true
                windowCodes.any { it == 1 || it == 3 } -> false
                else -> null
            }
            val liftgate = listOf("liftgateOperateState", "liftgateState", "tailgateState")
                .firstNotNullOfOrNull { readCode(raw, it) }
            val tailgateClosed = when {
                liftgate != null -> when (liftgate) {
                    2 -> true
                    1, 3 -> false
                    else -> null
                }

                else -> when (readCode(raw, "trunkDoor")) {
                    2 -> true
                    1 -> false
                    else -> null
                }
            }
            val air = firstCode(raw, "AutoAirConditioner", "airConditionerState", "airControlState", "acState")
            val airOn = air?.let { it == 1 }
            val airTemp = readNumber(
                raw, "mainAcTemperature", "airTemperature", "acTemperature", "hvacTempSetpoint"
            )?.takeIf { it in 16.0..32.0 }
            // 座椅加热：0 关闭，1..3 档；部分平台用 4 表示关闭，统一归为 0。
            val seatLevel = firstCode(raw, "mSeatHeating", "driverSeatHeating", "seatHeatingLevel")
                ?.let { if (it in 1..3) it else 0 }
            // 座椅通风与加热同构：0 关闭，1..3 档。
            val seatAiryLevel = firstCode(raw, "mSeatAiry", "driverSeatAiry", "seatAiryLevel")
                ?.let { if (it in 1..3) it else 0 }
            // 实测：skylightState 在下发“关闭天窗”成功后仍返回 1，未随车况变化，
            // 判定该字段不是天窗实时开合状态（疑似能力位），暂不用于展示；
            // 天窗卡片只反映本次指令结果，等抓到真实状态字段再打开这段解析。
            val sunroofOpen: Boolean? = null
            val sentinel = firstCode(raw, "sentinelModeState", "sentinelState", "guardModeState")
            val sentinelOn = sentinel?.let { it == 1 }
            // 实测车况字段：inCarTemperature / interiorTemperature 为车内温度（℃）。
            val inCarTemp = readSigned(raw, "inCarTemperature", "interiorTemperature")
                ?.takeIf { it in -40.0..80.0 }
            val latitude = readSigned(raw, "lat", "latitude", "carLat")
                ?.takeIf { it in -90.0..90.0 }
            val longitude = readSigned(raw, "lon", "lng", "longitude", "carLon")
                ?.takeIf { it in -180.0..180.0 }

            // 充电状态：实测充电中 chargingGun=1、chargingFlag=1，remainingCharge 按分钟递减；
            // 电压/电流带符号（充电时 totalCurrent 为负），功率优先取 instRegenPower。
            val charging = readCode(raw, "chargingFlag")?.let { it == 1 }
            val chargingGunConnected = readCode(raw, "chargingGun")?.let { it == 1 }
            val remainingCharge = readNumber(raw, "remainingCharge")
                ?.toInt()
                ?.takeIf { it > 0 && it < 100000 }
            val chargingVoltage = readNumber(raw, "totalVoltage")?.takeIf { it > 0.0 }
            val chargingCurrentRaw = readSigned(raw, "totalCurrent")
            val chargingCurrent = chargingCurrentRaw?.let { kotlin.math.abs(it) }
            val chargingPower = readNumber(raw, "instRegenPower")?.takeIf { it > 0.0 }
                ?: if (chargingVoltage != null && chargingCurrentRaw != null) {
                    kotlin.math.abs(chargingVoltage * chargingCurrentRaw) / 1000.0
                } else {
                    null
                }
            val updatedAt = raw.optString("time")
                .takeIf { it.length >= 16 && it[10] == ' ' }
                ?.substring(11, 16)

            return VehicleOverview(
                // 实测本车（T1Q-BEV）：mileageSurplus 恒为 0（燃油续航位），真实剩余续航在
                // comprehensiveMileage（188）；comprehensiveMileageCltc（402）是满电标称 CLTC。
                // 纯电车型优先取电续航字段，燃油/混动仍优先 mileageSurplus。
                rangeKm = readRange(
                    raw,
                    if (battery != null) {
                        arrayOf(
                            "comprehensiveMileage", "electricitymileage", "pureElectricRange",
                            "electric_range", "remaining_range", "mileageSurplus"
                        )
                    } else {
                        arrayOf(
                            "mileageSurplus", "remaining_range", "comprehensiveMileage",
                            "electricitymileage", "pureElectricRange", "electric_range"
                        )
                    }
                ),
                rangeCltcKm = readRange(
                    raw,
                    arrayOf("comprehensiveMileageCltc", "cltcRange", "cltc_range")
                ),
                energyPercent = energy,
                isEnergyBattery = battery != null,
                charging = charging,
                chargingGunConnected = chargingGunConnected,
                chargingRemainingMinutes = remainingCharge,
                chargingPowerKw = chargingPower,
                chargingVoltageV = chargingVoltage,
                chargingCurrentA = chargingCurrent,
                updatedAt = updatedAt,
                odometerKm = readNumber(raw, "odometer"),
                doorLocked = locked,
                windowsClosed = windowsClosed,
                tailgateClosed = tailgateClosed,
                airOn = airOn,
                airTargetTemp = airTemp,
                seatHeatLevel = seatLevel,
                seatAiryLevel = seatAiryLevel,
                sunroofOpen = sunroofOpen,
                sentinelOn = sentinelOn,
                inCarTemp = inCarTemp,
                latitude = latitude,
                longitude = longitude,
                online = online
            )
        }

        private fun firstCode(raw: JSONObject, vararg keys: String): Int? =
            keys.firstNotNullOfOrNull { readCode(raw, it) }

        private fun readCode(obj: JSONObject, key: String): Int? = when (val v = obj.opt(key)) {
            is Number -> v.toInt()
            is String -> v.toIntOrNull()
            else -> null
        }

        private fun parseTyres(raw: JSONObject): List<TyreInfo> {
            val unit = raw.optString("tyreUnit", "bar")
            fun toBar(value: Double, isKpa: Boolean): Double? {
                val bar = when {
                    isKpa || unit.equals("kPa", true) -> value / 100.0
                    unit.equals("psi", true) -> value / 14.5038
                    else -> value
                }
                return bar.takeIf { it.isFinite() && it in 0.0..20.0 }
            }
            fun pressure(vararg keys: String, kpa: Boolean = false): Double? {
                for (key in keys) {
                    val n = readNumber(raw, key) ?: continue
                    toBar(n, kpa)?.let { return it }
                }
                return null
            }
            fun warning(vararg keys: String): Boolean? {
                for (key in keys) {
                    if (!raw.has(key) || raw.isNull(key)) continue
                    return when (val v = raw.opt(key)) {
                        is Boolean -> v
                        is Number -> v.toDouble() != 0.0
                        is String -> v == "1" || v.equals("true", true)
                        else -> null
                    }
                }
                return null
            }
            return listOf(
                TyreInfo("左前", pressure("leftFrontTyrekPa", "lfbfPsi", kpa = true) ?: pressure("lFrontTyre"), warning("lFrontTyreCall")),
                TyreInfo("右前", pressure("rightFrontTyrekPa", "rhbfPsi", kpa = true) ?: pressure("rFrontTyre"), warning("rFrontTyreCall")),
                TyreInfo("左后", pressure("leftRearTyrekPa", "lfatPsi", kpa = true) ?: pressure("lRearTyre"), warning("lRearTyreCall")),
                TyreInfo("右后", pressure("rightRearTyrekPa", "rhatPsi", kpa = true) ?: pressure("rRearTyre"), warning("rRearTyreCall"))
            )
        }

        private fun commandDetail(result: CommandResult): String = listOfNotNull(
            result.result.takeIf { it.isNotEmpty() }?.let { "结果码：$it" },
            result.message.takeIf { it.isNotEmpty() },
            result.reasons.takeIf { it.length() > 0 }?.let { "原因：${pretty(it)}" }
        ).joinToString("\n").ifEmpty { "服务端已受理" }

        internal fun pretty(value: Any?): String = when (value) {
            is JSONObject -> runCatching { value.toString(2) }.getOrDefault(value.toString())
            is JSONArray -> runCatching { value.toString(2) }.getOrDefault(value.toString())
            else -> value?.toString().orEmpty()
        }
    }
}
