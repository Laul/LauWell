package com.laul.lauwell.core.common

import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor
import java.util.Locale

/**
 * A time of day as every screen shows it: 12h with AM / PM, "7:40 AM", "12:05 PM" (decision "Date + time
 * row on every record", revision 2026-11-29: all screens in 12h). English marks: the text around is English.
 */
fun clockTime(time: TemporalAccessor): String = ClockFormat.format(time)

/**
 * A time with its weekday, "Fri 10:15 AM": the dose menu's "Now" line, always (decision "Recording a dose",
 * 2026-12-19), and a take recorded on another day than its scheduled one.
 */
fun dayClockTime(time: TemporalAccessor): String = DayClockFormat.format(time)

private val ClockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val DayClockFormat = DateTimeFormatter.ofPattern("EEE h:mm a", Locale.ENGLISH)
