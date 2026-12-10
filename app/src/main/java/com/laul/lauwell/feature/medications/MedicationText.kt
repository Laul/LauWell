package com.laul.lauwell.feature.medications

import androidx.annotation.DrawableRes
import com.laul.lauwell.R
import com.laul.lauwell.core.common.clockTime
import com.laul.lauwell.core.medication.DoseOutcome
import com.laul.lauwell.core.medication.DoseState
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.MedicationDay
import com.laul.lauwell.core.medication.MedicationWithCourses
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.ui.components.MedicationForm
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// What the medication screens say, kept apart from the drawing so it can be tested (design boards 6, 7, 12).
// `{…}` marks the Mono parts (numbers and times), read by monoSpans. Times in 12 h (decision of 2026-11-29), where the
// design boards show 24 h.

/** A medication in the list, with the course shown for it (the current one, or the next to start). */
data class Listed(val medication: Medication, val course: MedicationCourse)

/** The list's three sections (design board 6): scheduled, as needed, and ended (collapsed). */
data class MedicationLists(
    val scheduled: List<Listed>,
    val asNeeded: List<Listed>,
    val ended: List<MedicationWithCourses>,
) {
    val isEmpty: Boolean get() = scheduled.isEmpty() && asNeeded.isEmpty() && ended.isEmpty()
}

/**
 * Splits [all] on [today]: a medication with a current course is scheduled (by its first time of day, then name) or
 * as needed (by name); one without, ended (by name), as is one whose courses were all deleted.
 */
fun medicationLists(all: List<MedicationWithCourses>, today: LocalDate): MedicationLists {
    val current = all.mapNotNull { entry -> entry.current(today)?.let { Listed(entry.medication, it) } }
    val (asNeeded, scheduled) = current.partition { it.course.schedule == Schedule.AsNeeded }
    return MedicationLists(
        scheduled = scheduled.sortedWith(compareBy<Listed> { it.course.schedule.doses.firstOrNull()?.time }.thenBy { it.medication.name.lowercase() }),
        asNeeded = asNeeded.sortedBy { it.medication.name.lowercase() },
        ended = all.filter { it.current(today) == null }.sortedBy { it.medication.name.lowercase() },
    )
}

/**
 * "{8:00 AM} · {8:00 PM} · daily", "{8:00 PM} · Mon · Thu", "Mon {8:00 AM} · Thu {8:00 PM}" (a time per day),
 * "Up to {4} a day": a list row's second line.
 */
fun scheduleLine(course: MedicationCourse): String = when (val schedule = course.schedule) {
    Schedule.AsNeeded -> asNeededText(course)
    is Schedule.OnDays -> if (schedule.perDay) timesText(course) else (timesOf(schedule.doses) + repeatsText(schedule, short = true)).joinToString(" · ")
    else -> (timesOf(schedule.doses) + repeatsText(schedule, short = true)).joinToString(" · ")
}

private fun timesOf(doses: List<ScheduledDose>) = doses.map { "{${clockTime(it.time)}}" }

private fun shortDay(day: DayOfWeek) = day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

/** "Up to {4} a day", or "As needed" without a most per day. */
fun asNeededText(course: MedicationCourse): String = course.maxPerDay?.let { "Up to {$it} a day" } ?: "As needed"

/** How often: "Daily" / "daily", "Mon · Thu", "Every {2} days" / "every {2} days", "As needed". */
fun repeatsText(schedule: Schedule, short: Boolean = false): String = when (schedule) {
    is Schedule.Daily -> if (short) "daily" else "Daily"
    is Schedule.OnDays -> schedule.days.sorted().joinToString(" · ") { shortDay(it) }
    is Schedule.EveryDays -> (if (short) "every" else "Every") + " {${schedule.interval}} days"
    Schedule.AsNeeded -> "As needed"
}

/**
 * The schedule's "Takes" row (board 7): "{1} × {3} a day", "{1} + {2} a day" when amounts differ, "{2} a day"; with a
 * time per day, the takes of each day: "Mon {1} · Thu {2}".
 */
fun takesText(course: MedicationCourse): String {
    val schedule = course.schedule
    if (schedule == Schedule.AsNeeded) return asNeededText(course)
    if (schedule is Schedule.OnDays && schedule.perDay) {
        return schedule.days.sorted().joinToString(" · ") { day ->
            "${shortDay(day)} " + schedule.doses.filter { it.day == day }.joinToString(" + ") { "{${amountText(it.amount ?: 1.0)}}" }
        }
    }
    val doses = schedule.doses
    val amounts = doses.map { it.amount }
    return when {
        amounts.all { it == null } -> "{${doses.size}} a day"
        amounts.distinct().size == 1 -> "{${amountText(amounts.first()!!)}} × {${doses.size}} a day"
        else -> amounts.joinToString(" + ") { "{${amountText(it ?: 1.0)}}" } + " a day"
    }
}

/** The "Times" row: "{8:00 AM} · {2:00 PM} · {8:00 PM}", or with a time per day "Mon {8:00 AM} · Thu {8:00 PM}". */
fun timesText(course: MedicationCourse): String {
    val schedule = course.schedule
    if (schedule is Schedule.OnDays && schedule.perDay) {
        return schedule.days.sorted().joinToString(" · ") { day ->
            "${shortDay(day)} " + timesOf(schedule.doses.filter { it.day == day }.sortedBy { it.time }).joinToString(" ")
        }
    }
    return timesOf(schedule.doses).joinToString(" · ")
}

/** The time-of-day icon of [time] (design flow A v3): sunrise 5-11, sun 12-16, sunset 17-20, moon 21-4. */
@DrawableRes
fun timeOfDayIcon(time: LocalTime): Int = when (time.hour) {
    in 5..11 -> R.drawable.ic_time_sunrise
    in 12..16 -> R.drawable.ic_time_sun
    in 17..20 -> R.drawable.ic_time_sunset
    else -> R.drawable.ic_time_moon
}

/** "1", "0.5", "1.5": an amount as typed, without a trailing ".0". */
fun amountText(amount: Double): String =
    if (amount == Math.floor(amount)) amount.toLong().toString() else amount.toBigDecimal().stripTrailingZeros().toPlainString()

/** "12 Nov", or "12 Nov 2025" outside [today]'s year. */
fun dayText(day: LocalDate, today: LocalDate): String =
    day.format(if (day.year == today.year) DayMonth else DayMonthYear)

/** "Today", "Tomorrow", "Yesterday" or [dayText]. */
fun relativeDayText(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> dayText(day, today)
}

/**
 * A course that was ended but still runs to its last day: "Ends {today} · dose changed". Null for a course with no
 * end set, or only a planned one ("for N days", no reason): that one can still be ended early.
 */
fun endingText(course: MedicationCourse, today: LocalDate): String? {
    val reason = course.endReason ?: return null
    val lastDay = course.lastDay ?: return null
    return "Ends {${relativeDayText(lastDay, today).lowercase()}} · ${reason.label.lowercase()}"
}

/**
 * An earlier course, two lines (board 7): "{1} capsule · {8:00 PM}" (or how often, as needed), then
 * "3 Oct to 12 Nov · dose changed".
 */
fun earlierLines(course: MedicationCourse, today: LocalDate): Pair<String, String> {
    val first = when (course.schedule) {
        Schedule.AsNeeded -> asNeededText(course)
        else -> {
            val amount = course.schedule.doses.firstOrNull()?.amount
            val unit = course.doseUnit?.takeIf { it.isNotBlank() }
            listOfNotNull(amount?.let { listOfNotNull("{${amountText(it)}}", unit).joinToString(" ") }, timesText(course).ifEmpty { null })
                .joinToString(" · ")
        }
    }
    val end = course.lastDay?.let { dayText(it, today) } ?: "now"
    val second = "${dayText(course.start, today)} to $end" + (course.endReason?.let { " · ${it.label.lowercase()}" } ?: "")
    return first to second
}

/** "300 mg · capsule": a medication's strength and dose unit or form, under its name on the detail (board 7). */
fun strengthLine(medication: Medication, course: MedicationCourse?): String =
    listOfNotNull(medication.strength?.takeIf { it.isNotBlank() }, (course?.doseUnit ?: unitFor(medication.form))?.takeIf { it.isNotBlank() })
        .joinToString(" · ")

/** What a dose counts, from the form: "Tablet, delayed release" → "tablet"; null without a form. */
fun unitFor(form: String?): String? = form?.substringBefore(',')?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

/** What one take of [form] counts: "tablet", "puff", "mL"; null for Other. */
fun doseUnitFor(form: MedicationForm): String? = when (form) {
    MedicationForm.Tablet -> "tablet"
    MedicationForm.Capsule -> "capsule"
    MedicationForm.Softgel -> "softgel"
    MedicationForm.Powder -> "scoop"
    MedicationForm.Liquid -> "mL"
    MedicationForm.Drops -> "drop"
    MedicationForm.Injection -> "injection"
    MedicationForm.Cream -> "application"
    MedicationForm.Inhaler -> "puff"
    MedicationForm.Spray -> "spray"
    MedicationForm.Patch -> "patch"
    MedicationForm.Other -> null
}

/** A day of the detail's "Last 7 days" (board 7), for one scheduled medication. */
enum class DayMark {
    /** Every dose taken on time: teal. */
    OnTime,

    /** Every dose taken, one late at least: amber. */
    Late,

    /** A dose skipped or missed: empty. */
    Missed,

    /** Today, doses still to take: empty, not counted as a miss. */
    Open,

    /** Nothing due that day (not in the course, or not one of its days): no dot. */
    None,
}

/** How [medication] went on [day] at [now] (only its scheduled doses count). */
fun dayMark(day: MedicationDay, medication: ThingId, now: LocalDateTime): DayMark {
    val slots = day.slots.filter { it.medication.id == medication }
    return when {
        slots.isEmpty() -> DayMark.None
        slots.any { it.taken?.outcome != DoseOutcome.Taken && !it.isOpen(now) } -> DayMark.Missed
        slots.any { it.isOpen(now) } -> DayMark.Open
        slots.all { it.state == DoseState.OnTime } -> DayMark.OnTime
        else -> DayMark.Late
    }
}

/** How many as-needed takes of [medication] were logged on [day]. */
fun asNeededCount(day: MedicationDay, medication: ThingId): Int =
    day.asNeeded.filter { it.medication.id == medication }.sumOf { it.takes.size }

/** "M", "T", "W"…: a day's initial under its dot. */
fun dayInitial(day: DayOfWeek): String = day.getDisplayName(TextStyle.NARROW, Locale.ENGLISH)

private val DayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val DayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
