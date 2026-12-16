package com.hexl.chery.watch

import com.hexl.chery.watch.data.WatchAction
import com.hexl.chery.watch.data.WatchOverview
import com.hexl.chery.watch.data.WatchParser
import com.hexl.chery.watch.data.WatchSession
import com.hexl.chery.watch.data.WatchText
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchLogicTest {

    @Test
    fun `parses ntsP battery range and controls`() {
        val raw = JSONObject()
            .put("electricitySurplus", "82")
            .put("comprehensiveMileage", 402)
            .put("mileageSurplus", 0)
            .put("doorLock", "0")
            .put("liftgateOperateState", "2")
            .put("AutoAirConditioner", "0")
            .put("mainAcTemperature", "25")
            .put("frontLeftWindowState", "2")
            .put("frontRightWindowState", "2")
            .put("backLeftWindowState", "2")
            .put("backRightWindowState", "2")
            .put("online", true)

        val overview = WatchParser.parseOverview(raw)

        assertEquals(82, overview.batteryInt)
        assertEquals(402, overview.rangeInt)
        assertTrue(overview.isBattery)
        assertEquals(true, overview.doorLocked)
        assertEquals(true, overview.tailgateClosed)
        assertEquals(false, overview.airOn)
        assertEquals(25, overview.airTempInt)
        assertEquals(true, overview.windowsClosed)
        assertEquals(true, overview.online)
    }

    @Test
    fun `prefers positive electric range over placeholder zero`() {
        val raw = JSONObject()
            .put("electricitySurplus", 47)
            .put("comprehensiveMileage", 188)
            .put("mileageSurplus", 0)
            .put("pureElectricRange", 0)

        val overview = WatchParser.parseOverview(raw)

        assertEquals(47, overview.batteryInt)
        assertEquals(188, overview.rangeInt)
    }

    @Test
    fun `all zero range stays zero and missing energy is neutral`() {
        val raw = JSONObject()
            .put("mileageSurplus", 0)
            .put("comprehensiveMileage", 0)
        val overview = WatchParser.parseOverview(raw)
        assertNull(overview.batteryPercent)
        assertEquals(0, overview.rangeInt)
        assertNull(overview.airOn)
        assertNull(overview.tailgateClosed)
        assertNull(overview.doorLocked)
        assertNull(overview.windowsClosed)
    }

    @Test
    fun `fuel vehicle uses fuel fields`() {
        val raw = JSONObject()
            .put("oilSurplus", 64)
            .put("mileageSurplus", 510)
            .put("doorLock", "1")
        val overview = WatchParser.parseOverview(raw)
        assertFalse(overview.isBattery)
        assertEquals(64, overview.batteryInt)
        assertEquals(510, overview.rangeInt)
        assertEquals(false, overview.doorLocked)
    }

    @Test
    fun `air action follows off on and set temperature states`() {
        val off = WatchOverview(airOn = false, airTargetTemp = 25.0)
        assertEquals("开启空调", WatchText.airActionLabel(off, 25))
        assertTrue(WatchText.airShouldTurnOn(off, 25))
        assertEquals("空调已开启 · 25℃", WatchText.airSuccessText(off, 25))

        val on = WatchOverview(airOn = true, airTargetTemp = 25.0)
        assertEquals("关闭空调", WatchText.airActionLabel(on, 25))
        assertFalse(WatchText.airShouldTurnOn(on, 25))
        assertEquals("空调已关闭", WatchText.airSuccessText(on, 25))

        assertEquals("设为 27℃", WatchText.airActionLabel(on, 27))
        assertTrue(WatchText.airShouldTurnOn(on, 27))
        assertEquals("空调已设为 27℃", WatchText.airSuccessText(on, 27))
    }

    @Test
    fun `tailgate lock and window actions follow current state safely`() {
        assertEquals(WatchAction.TAILGATE_OPEN, WatchText.tailgateAction(null))
        assertEquals(WatchAction.TAILGATE_OPEN, WatchText.tailgateAction(true))
        assertEquals(WatchAction.TAILGATE_CLOSE, WatchText.tailgateAction(false))

        assertEquals(WatchAction.LOCK, WatchText.lockAction(false))
        assertEquals(WatchAction.UNLOCK, WatchText.lockAction(true))
        assertNull(WatchText.lockAction(null))

        assertEquals(WatchAction.WINDOW_CLOSE, WatchText.windowAction(null))
        assertEquals(WatchAction.WINDOW_CLOSE, WatchText.windowAction(false))
        assertEquals(WatchAction.WINDOW_OPEN, WatchText.windowAction(true))
    }

    @Test
    fun `overview and session json round trip`() {
        val overview = WatchOverview(
            batteryPercent = 82.0,
            rangeKm = 402.0,
            airOn = true,
            airTargetTemp = 26.0,
            tailgateClosed = false,
            doorLocked = true,
            windowsClosed = null,
            online = true
        )
        val restored = WatchOverview.fromJson(overview.toJson().toString())!!
        assertEquals(overview, restored)

        val session = WatchSession(
            phone = "13800000000",
            deviceId = "dev",
            accessToken = "a",
            sdkToken = "s",
            loginAtMillis = 123L,
            appJson = "{\"refreshToken\":\"r\"}",
            sdkJson = "{\"sdk_token\":\"s\"}"
        )
        val sessionRestored = WatchSession.fromJson(session.toJson())!!
        assertEquals(session, sessionRestored)
        val sdkJson = JSONObject(sessionRestored.toCherySessionJson())
        assertEquals(session.phone, sdkJson.optString("phone"))
        assertEquals("r", sdkJson.optJSONObject("app")!!.optString("refreshToken"))
        assertEquals("s", sdkJson.optJSONObject("sdk")!!.optString("sdk_token"))
    }

    @Test
    fun `vehicle parser keeps only valid vins and falls back to default name`() {
        val vehicles = WatchParser.parseVehicles(
            listOf(
                JSONObject().put("vin", "VIN1").put("plateNo", "辽A·D12345"),
                JSONObject().put("vin", "")
            )
        )
        assertEquals(1, vehicles.size)
        assertEquals("我的爱车", vehicles.first().name)
        assertEquals("辽A·D12345", vehicles.first().plate)
    }
}
