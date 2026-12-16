package com.hexl.chery.watch

import com.hexl.chery.watch.data.SeatMode
import com.hexl.chery.watch.data.TravelReservation
import org.junit.Assert.assertEquals
import org.junit.Test

/** 预约出行的纯本地逻辑：时间/重复日期显示、摘要与参数规范化。 */
class TravelReservationTest {

    @Test
    fun defaultSummary_showsDailyAirAndTime() {
        val r = TravelReservation()
        assertEquals("07:30", r.timeLabel)
        assertEquals("每天", r.cycleLabel)
        assertEquals("每天 07:30 · 空调 25℃", r.summary())
    }

    @Test
    fun cycleLabels_coverSingleAndWeekdays() {
        assertEquals("仅一次", TravelReservation(cycle = emptyList()).cycleLabel)
        assertEquals("周一、周三、周五", TravelReservation(cycle = listOf(1, 3, 5)).cycleLabel)
        assertEquals("周日", TravelReservation(cycle = listOf(7)).cycleLabel)
    }

    @Test
    fun summary_includesSeatAndDefrost() {
        val r = TravelReservation(
            hour = 6,
            minute = 5,
            cycle = listOf(1, 2, 3, 4, 5),
            temperature = 22,
            seatMode = SeatMode.AIRY,
            seatLevel = 3,
            frontDefrost = true
        ).normalized()
        assertEquals("06:05", r.timeLabel)
        assertEquals("周一、周二、周三、周四、周五", r.cycleLabel)
        assertEquals(
            "周一、周二、周三、周四、周五 06:05 · 空调 22℃ · 主驾座椅通风 3档 · 前除霜",
            r.summary()
        )
    }

    @Test
    fun normalized_clampsValuesAndDedupsCycle() {
        val r = TravelReservation(
            hour = 25,
            minute = 61,
            cycle = listOf(3, 1, 3, 9),
            airOn = true,
            temperature = 40,
            seatLevel = 5
        ).normalized()
        assertEquals(23, r.hour)
        assertEquals(59, r.minute)
        assertEquals(listOf(1, 3), r.cycle)
        assertEquals(32, r.temperature)
        assertEquals(3, r.seatLevel)
        assertEquals("23:59", r.timeLabel)
    }

    @Test
    fun featuresLabel_showsClimateOnly() {
        assertEquals("空调 25℃", TravelReservation().featuresLabel)
        assertEquals(
            "空调关闭",
            TravelReservation(airOn = false, seatLevel = 0, cycle = emptyList()).featuresLabel
        )
    }

    @Test
    fun summary_marksAirOffAndClosedSeat() {
        val r = TravelReservation(airOn = false, seatLevel = 0, cycle = emptyList())
        assertEquals("仅一次 07:30 · 空调关闭", r.summary())
    }
}
