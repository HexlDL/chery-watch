package com.hexl.chery.watch

import com.hexl.chery.watch.data.TripPoint
import com.hexl.chery.watch.data.TripSegment
import com.hexl.chery.watch.data.VehicleOverview
import com.hexl.chery.watch.ui.main.detailTimeText
import com.hexl.chery.watch.ui.main.estimateTripEnergy
import com.hexl.chery.watch.ui.main.mergeRecent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** 行程详情页的两处纯逻辑：最近一次与分段的合并、详情页时间行。 */
class TripDetailLogicTest {

    private fun segment(
        start: String = "大东区",
        end: String = "浑南区",
        km: Double = 21.4,
        maxSpeed: Double? = 8.0,
        points: Int = 257,
        startTime: String = "2026-12-14 07:06:00",
        endTime: String = "2026-12-14 08:17:00"
    ) = TripSegment(
        startTime = startTime,
        endTime = endTime,
        mileageKm = km,
        durationMinutes = 72.0,
        avgSpeedKmh = 17.9,
        maxSpeedKmh = maxSpeed,
        startLabel = start,
        endLabel = end,
        points = List(points) { TripPoint(123.4 + it * 1e-4, 41.8 + it * 1e-4) }
    )

    @Test
    fun mergeRecent_usesRicherSegmentWhenSameTrip() {
        // /last 接口不给最高速度、也不带轨迹，同段信息应取分段列表里的那份。
        val recent = segment(maxSpeed = null, points = 0)
        val full = segment()
        val merged = mergeRecent(recent, listOf(full))
        assertSame(full, merged)
    }

    @Test
    fun mergeRecent_keepsRecentWhenNoMatch() {
        val recent = segment(start = "和平区", end = "沈河区", km = 2.9, maxSpeed = null)
        val other = segment()
        assertSame(recent, mergeRecent(recent, listOf(other)))
    }

    @Test
    fun mergeRecent_ignoresSegmentWithoutMaxSpeed() {
        // 分段本身也没有更高速度时，没必要替换（保留接口原始数据）。
        val recent = segment(maxSpeed = null, points = 0)
        val thin = segment(maxSpeed = null, points = 10)
        assertSame(recent, mergeRecent(recent, listOf(thin)))
    }

    @Test
    fun detailTimeText_includesDateAndRange() {
        assertEquals("12/14 · 07:06 → 08:17", detailTimeText(segment()))
    }

    @Test
    fun detailTimeText_fallsBackWhenNoStartTime() {
        assertEquals("", detailTimeText(segment(startTime = "", endTime = "")))
    }

    @Test
    fun estimateTripEnergy_usesCurrentSocAndRange() {
        val overview = VehicleOverview(
            rangeKm = 188.0,
            rangeCltcKm = 402.0,
            energyPercent = 71.0,
            isEnergyBattery = true
        )
        val estimate = estimateTripEnergy(segment(km = 35.126), overview)
        assertNotNull(estimate)
        // 满电续航 ≈ 188 * 100 / 71 ≈ 264.8 km，35.126 km 约耗 13.3%；按 402 km CLTC 换算容量约 52.3 kWh。
        assertEquals(13.27, estimate!!.percentUsed, 0.05)
        assertEquals(6.93, estimate.kwhUsed!!, 0.05)
    }

    @Test
    fun estimateTripEnergy_returnsNullWithoutEnergyData() {
        assertNull(estimateTripEnergy(segment(), null))
        assertNull(
            estimateTripEnergy(
                segment(),
                VehicleOverview(energyPercent = 71.0, isEnergyBattery = false)
            )
        )
        assertNull(
            estimateTripEnergy(
                segment(km = 0.0),
                VehicleOverview(rangeKm = 188.0, energyPercent = 71.0)
            )
        )
    }

    @Test
    fun estimateTripEnergy_clampsPercentAndAllowsMissingCltc() {
        val overview = VehicleOverview(rangeKm = 10.0, energyPercent = 80.0)
        val estimate = estimateTripEnergy(segment(km = 100.0), overview)
        assertNotNull(estimate)
        assertEquals(100.0, estimate!!.percentUsed, 0.001)
        assertNull(estimate.kwhUsed)
    }
}
