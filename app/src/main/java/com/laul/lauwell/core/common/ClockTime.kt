package com.laul.lauwell.core.common

import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor
import java.util.Locale

/**
 * A time of day as every screen shows it: 12h with AM / PM, "7:40 AM", "12:05 PM" (decision "Date + time
 * row on every record", revision 2026-11-29: all screens in 12h). English marks: the text around is English.
 */
fun clockTime(time: TemporalAccessor): String = ClockFormat.format(time)

private val ClockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
