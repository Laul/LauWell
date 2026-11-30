package com.laul.lauwell.feature.tracker

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WeekLabelTest {

    @Test
    fun `a week reads as its first and last day`() {
        assertEquals("10 – 16 Oct", weekLabel(LocalDate.of(2026, 10, 16)))
        assertEquals("28 Sep – 4 Oct", weekLabel(LocalDate.of(2026, 10, 4)))
    }

    @Test
    fun `the week's dates run oldest first, ending on its last day`() {
        val dates = weekDates(LocalDate.of(2026, 10, 16))
        assertEquals(LocalDate.of(2026, 10, 10), dates.first())
        assertEquals(LocalDate.of(2026, 10, 16), dates.last())
        assertEquals(7, dates.size)
    }

    @Test
    fun `a far day lands in the middle of the 7 days, never past today`() {
        val today = LocalDate.of(2026, 11, 29)
        // Thu 12 Nov: 9 – 15 Nov, the label following the range.
        assertEquals(LocalDate.of(2026, 11, 15), centeredEnd(LocalDate.of(2026, 11, 12), today))
        assertEquals("9 – 15 Nov", weekLabel(centeredEnd(LocalDate.of(2026, 11, 12), today)))
        assertEquals(today, centeredEnd(today.minusDays(1), today))
    }
}
