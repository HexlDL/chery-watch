package com.hexl.chery.watch

import com.hexl.chery.watch.ui.home.formatChargingRemainingMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChargingStatusTest {
    @Test
    fun formatsRemainingChargeMinutes() {
        assertEquals("8 小时 4 分", formatChargingRemainingMinutes(484))
        assertEquals("8 小时", formatChargingRemainingMinutes(480))
        assertEquals("45 分钟", formatChargingRemainingMinutes(45))
        assertNull(formatChargingRemainingMinutes(0))
        assertNull(formatChargingRemainingMinutes(null))
    }
}
