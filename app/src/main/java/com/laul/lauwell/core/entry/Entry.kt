package com.laul.lauwell.core.entry

import com.laul.lauwell.core.catalog.EntryTemplate
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.record.Provenance
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.record.RecordingMethod
import com.laul.lauwell.core.record.Source
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The form engine's rules, apart from drawing (Notion: *Form engine*): what an entry card holds, when
 * it is saved, and the words the severity stepper shows. A card's values are keyed by
 * `Quantity.key`; a key is absent until its field is set.
 */

/** Every quantity has a value: the card is saved. A card with some values only is skipped, like an empty one. */
fun isComplete(metric: MetricDefinition, values: Map<String, Double>): Boolean =
    metric.quantities.isNotEmpty() && metric.quantities.all { it.key in values }

/** When an entry is taken: [at], and whether the user gave its time of day ([timeSet]). */
data class EntryTime(val at: ZonedDateTime, val timeSet: Boolean)

/**
 * The rule for time (Notion → Decisions Tracker: *Recording time is optional*, 2026-11-28): the chosen
 * [day] at the chosen [time]; with no time, the start of that day (00:00, or the first moment after a
 * clock change at midnight) and untimed, so charts keep a real timestamp and the app shows the date only.
 */
fun entryTime(day: LocalDate, time: LocalTime?, zone: ZoneId): EntryTime =
    if (time != null) EntryTime(ZonedDateTime.of(day, time, zone), timeSet = true)
    else EntryTime(day.atStartOfDay(zone), timeSet = false)

/**
 * The time a new entry starts with, and keeps until the user sets or clears it (decision "Date + time
 * row on every record", revision 2026-11-29): [now] on [today], none on an earlier day, so a past day
 * is never given today's clock. Shared by the quick-log sheet and the Add records cards.
 */
fun suggestedTime(day: LocalDate, today: LocalDate, now: LocalTime): LocalTime? = now.takeIf { day == today }

/**
 * An entry's day and time of day as the date + time row shows them, in the offset it was taken in
 * ([zone] for an entry without one); no time when it is untimed.
 */
fun entryDayTime(entry: Measurement, zone: ZoneId): Pair<LocalDate, LocalTime?> {
    val at = entry.time.atZone(entry.zoneOffset ?: zone)
    return at.toLocalDate() to at.toLocalTime().takeIf { entry.timeSet }
}

/**
 * When an edited [original] is taken, from its row's [day] and [time]: exactly as it was while they
 * still read the same (8:13 stays 8:13 though the drums step by 5 minutes, in its own offset); else
 * [entryTime] in [zone].
 */
fun editedEntryTime(original: Measurement, day: LocalDate, time: LocalTime?, zone: ZoneId): EntryTime =
    if (entryDayTime(original, zone) == (day to time)) {
        EntryTime(original.time.atZone(original.zoneOffset ?: zone), original.timeSet)
    } else {
        entryTime(day, time, zone)
    }

/**
 * The record a complete card becomes, taken [at]: logged by hand, in the offset where it was taken, so
 * it lands on the right local day; [timeSet] false when the user gave no time of day ([entryTime]).
 * Editing an [original] keeps its links, note and creation time, and stamps the edit; its time is
 * [at] (the sheet's row, [editedEntryTime]).
 */
fun entryRecord(
    id: RecordId,
    metric: MetricDefinition,
    values: Map<String, Double>,
    at: ZonedDateTime,
    clock: Clock,
    original: Measurement? = null,
    timeSet: Boolean = true,
): Measurement {
    val template = requireNotNull(metric.entry) { "${metric.id} can't be logged by hand" }
    require(isComplete(metric, values) && values.keys.size == metric.quantities.size) { "${metric.id}: values ${values.keys} don't match its quantities" }
    metric.quantities.forEach { quantity ->
        val value = values.getValue(quantity.key)
        quantity.scale?.let { require(value % 1.0 == 0.0 && value.toInt() in it) { "$value is off ${metric.id}'s scale" } }
        if (template == EntryTemplate.Numbers) require(value >= 0) { "${metric.id}: ${quantity.key} can't be negative" }
    }
    val now = Instant.now(clock)
    return Measurement(
        id = id,
        metric = metric.id,
        time = at.toInstant(),
        zoneOffset = at.offset,
        values = values,
        provenance = original?.provenance?.copy(editedAt = now)
            ?: Provenance(Source.Manual, recordingMethod = RecordingMethod.Manual, recordedAt = now),
        links = original?.links.orEmpty(),
        note = original?.note,
        timeSet = timeSet,
    )
}

/** The word under a severity (design board K): 0 No symptoms, 1 Barely there, 2–3 Mild, 4–6 Moderate, 7–8 Strong, 9 Severe, 10 Worst. */
fun severityWord(value: Int): String = when (value) {
    0 -> "No symptoms"
    1 -> "Barely there"
    2, 3 -> "Mild"
    4, 5, 6 -> "Moderate"
    7, 8 -> "Strong"
    9 -> "Severe"
    10 -> "Worst"
    else -> throw IllegalArgumentException("$value is off the 0–10 severity scale")
}

/**
 * When the previous entry was, as the stepper's hint and comparison say it: "today", "yesterday",
 * a weekday within the last week ("Mon"), else the date ("12 Nov").
 */
fun previousLabel(day: LocalDate, today: LocalDate): String = when {
    day == today -> "today"
    day == today.minusDays(1) -> "yesterday"
    day.isAfter(today.minusDays(7)) -> day.format(WeekdayFormat)
    else -> day.format(DateFormat)
}

/** Which way a severity moved since the previous entry; higher is worse. */
enum class Trend { Same, Worse, Better }

/** The line under the stepper's word: "Same as yesterday", "+2 vs yesterday · worse", "−4 vs Mon · better". */
data class Comparison(val text: String, val trend: Trend)

fun severityComparison(value: Int, previous: Int, previousLabel: String): Comparison {
    val change = value - previous
    return when {
        change == 0 -> Comparison("Same as $previousLabel", Trend.Same)
        change > 0 -> Comparison("+$change vs $previousLabel · worse", Trend.Worse)
        else -> Comparison("−${-change} vs $previousLabel · better", Trend.Better)
    }
}

/** The previous entry a stepper shows as its hint: its value and when it was. */
data class PreviousValue(val value: Int, val label: String)

// English names: the app is in English (as in DayList).
private val WeekdayFormat = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val DateFormat = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
