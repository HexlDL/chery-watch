package com.hexl.chery.watch.data

import org.json.JSONObject

/**
 * 手表端的车况解析，与手机端 VehicleRepository.parseOverview 保持同一口径：
 * - 纯电车型优先取电续航字段（本车 T1Q-BEV 的 mileageSurplus 恒为 0，真实续航在 comprehensiveMileage）；
 * - 电量/续航/四类车控状态解析不到时返回 null，由界面显示中性状态；
 * - 天窗等手表不展示的字段不解析，减少无用逻辑。
 */
object WatchParser {

    fun parseVehicles(values: List<JSONObject>): List<WatchVehicle> = values.map { value ->
        val name = listOf("carName", "vehicleName", "modelName", "nickName")
            .firstOrNull { !value.optString(it).isNullOrEmpty() && value.optString(it) != "null" }
            ?.let { value.optString(it) }
            ?.takeIf { it.isNotBlank() }
            ?: "我的爱车"
        val plate = listOf("plateNo", "licensePlate", "carPlate", "plateNumber", "vehiclePlate")
            .firstOrNull { !value.optString(it).isNullOrEmpty() && value.optString(it) != "null" }
            ?.let { value.optString(it) }
            .orEmpty()
        WatchVehicle(vin = value.optString("vin"), name = name, plate = plate)
    }.filter { it.vin.isNotBlank() }

    fun parseOverview(raw: JSONObject): WatchOverview {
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

        val online = when (val v = raw.opt("online")) {
            is Boolean -> v
            is Number -> v.toInt() == 1
            is String -> v == "1" || v.equals("true", true)
            else -> null
        }

        val range = readRange(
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
        )

        return WatchOverview(
            batteryPercent = energy,
            rangeKm = range,
            isBattery = battery != null || fuel == null,
            airOn = airOn,
            airTargetTemp = airTemp,
            tailgateClosed = tailgateClosed,
            doorLocked = locked,
            windowsClosed = windowsClosed,
            online = online
        )
    }

    /** 多字段回退时优先取正值，避免被占位的 0 截断；全部为 0 时才按 0 返回。 */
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

    private fun firstCode(raw: JSONObject, vararg keys: String): Int? =
        keys.firstNotNullOfOrNull { readCode(raw, it) }

    private fun readCode(obj: JSONObject, key: String): Int? = when (val v = obj.opt(key)) {
        is Number -> v.toInt()
        is String -> v.toIntOrNull()
        else -> null
    }
}
