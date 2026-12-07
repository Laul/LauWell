package com.laul.lauwell.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.laul.lauwell.core.medication.DoseState
import com.laul.lauwell.core.medication.doseTiming
import com.laul.lauwell.core.medication.isInDoseWindow
import java.time.LocalDateTime

class DoseTest {

    private val eight = LocalDateTime.of(2026, 12, 5, 20, 0)

    @Test
    fun `the check records alone within one hour either side of the scheduled time`() {
        assertTrue(isInDoseWindow(eight, eight))
        assertTrue(isInDoseWindow(eight, eight.plusMinutes(60)))
        assertTrue(isInDoseWindow(eight, eight.minusMinutes(60)))
        assertFalse(isInDoseWindow(eight, eight.plusMinutes(60).plusSeconds(1)))
        assertFalse(isInDoseWindow(eight, eight.minusMinutes(61)))
    }

    @Test
    fun `the window runs across midnight`() {
        val lateEvening = LocalDateTime.of(2026, 12, 5, 23, 30)
        assertTrue(isInDoseWindow(lateEvening, lateEvening.plusMinutes(50)))
    }

    @Test
    fun `a take more than one hour from its target is late, early or after`() {
        assertEquals(DoseState.OnTime, doseTiming(eight, eight.plusMinutes(45)))
        assertEquals(DoseState.Late, doseTiming(eight, eight.plusMinutes(95)))
        assertEquals(DoseState.Late, doseTiming(eight, eight.minusMinutes(90)))
    }
}
