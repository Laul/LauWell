package com.laul.lauwell.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DateTimeRowTest {

    private val today = LocalDate.of(2026, 11, 27)

    @Test
    fun `the strip runs from its first day to today, and keeps an older chosen day`() {
        val days = stripDays(today.minusDays(5), today, today)
        assertEquals(6, days.size)
        assertEquals(today.minusDays(5), days.first())
        assertEquals(today, days.last())
        assertEquals(today.minusDays(9), stripDays(today.minusDays(5), today, today.minusDays(9)).first())
    }

    @Test
    fun `the chosen day shows as far right as it can, today rightmost`() {
        val days = stripDays(today.minusDays(10), today, today)
        assertEquals(7, stripStart(days, today)) // shows 24, 25, 26, 27
        assertEquals(5, stripStart(days, today.minusDays(2)))
        assertEquals(0, stripStart(days, today.minusDays(9)))
    }

    @Test
    fun `today is named, other days by their weekday`() {
        assertEquals("Today", stripDayName(today, today))
        assertEquals("Thu", stripDayName(LocalDate.of(2026, 11, 26), today))
    }

    @Test
    fun `the drums open on 5-minute steps and turn around the clock`() {
        assertEquals(LocalTime.of(8, 10), drumTime(LocalTime.of(8, 14, 59)))
        assertEquals(LocalTime.of(0, 15), stepHour(LocalTime.of(23, 15), 1))
        assertEquals(LocalTime.of(23, 15), stepHour(LocalTime.of(0, 15), -1))
        assertEquals(LocalTime.of(8, 0), stepMinute(LocalTime.of(8, 55), 1))
        assertEquals(LocalTime.of(8, 55), stepMinute(LocalTime.of(8, 0), -1))
        assertEquals(LocalTime.of(8, 25), stepMinute(LocalTime.of(8, 15), 2))
        assertEquals("07:40", timeText(LocalTime.of(7, 40)))
    }
}
