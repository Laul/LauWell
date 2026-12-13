package com.laul.lauwell.feature.medications

import com.laul.lauwell.core.medication.DrugMatch
import com.laul.lauwell.core.medication.MedicationCourse
import com.laul.lauwell.core.medication.Schedule
import com.laul.lauwell.core.medication.ScheduledDose
import com.laul.lauwell.core.medication.TakeWith
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.Medication
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.thing.ThingSource
import com.laul.lauwell.core.ui.components.MedicationForm
import com.laul.lauwell.core.ui.components.PillColor
import com.laul.lauwell.core.ui.components.PillLook
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** "Repeats" in the add flow (design flow A v3): one swipeable row of pills. */
enum class Repeat(val label: String) {
    Daily("Daily"),
    OnEach("On each…"),
    EveryFew("Every few days"),
    AsNeeded("As needed"),
}

/** The units offered beside the strength's amount. */
val StrengthUnits = listOf("mg", "µg", "g", "IU", "mL", "%")

/**
 * What the add flow's form holds (design flow A v3), from the first field to "Add medication". Name, strength and form
 * are needed; the schedule always has a value (Daily at 8:00 AM to start). [medication] is the catalogue entry it
 * starts from, null for a new one.
 *
 * [doses] are the takes. For [Repeat.OnEach] each take carries its weekday (one of [days]); otherwise none does.
 *
 * @param forDays how long the course lasts, its first day included; null: no end.
 */
data class MedicationDraft(
    val medication: Medication? = null,
    val name: String = "",
    val amount: String = "",
    val unit: String = StrengthUnits.first(),
    val form: MedicationForm? = null,
    val color: PillColor? = null,
    val repeat: Repeat = Repeat.Daily,
    val days: Set<DayOfWeek> = emptySet(),
    val everyDays: Int = 2,
    val doses: List<ScheduledDose> = listOf(DefaultDose),
    val takeWith: TakeWith = TakeWith.AnyTime,
    val start: LocalDate,
    val forDays: Int? = null,
    val note: String = "",
    /** Kept from the course it follows, not edited here. */
    val indication: String? = null,
    val maxPerDay: Int? = null,
    /** Matched to Health Canada's record: name, strength and form are locked ([locked]). */
    val found: FoundDrug? = null,
) {
    /** Name, strength and form come from Health Canada and can't be edited. */
    val locked: Boolean get() = found != null

    /** Under the name in the card: "Tablet · oral" (the route only for a Health Canada match). */
    val formLine: String? get() = form?.let { listOfNotNull(it.label, found?.route?.takeIf(String::isNotBlank)).joinToString(" · ") }

    /** What is still needed before "Add medication": "Name", "Strength", "Form", "Days". Empty: ready. */
    val stillNeeded: List<String>
        get() = buildList {
            if (name.isBlank()) add("Name")
            if (amount.isBlank()) add("Strength")
            if (form == null) add("Form")
            if (repeat == Repeat.OnEach && days.isEmpty()) add("Days")
        }

    val isComplete: Boolean get() = stillNeeded.isEmpty()

    /** "500 mg", or the amount alone when it carries no unit. */
    val strength: String get() = listOf(amount.trim(), unit.trim()).filter { it.isNotEmpty() }.joinToString(" ").takeIf { amount.isNotBlank() }.orEmpty()

    /** "Calcium 500 mg". */
    val label: String get() = listOf(name.trim(), strength).filter { it.isNotEmpty() }.joinToString(" ")

    /** The icon: the form in its color, white until one is picked. */
    val look: PillLook? get() = form?.let { PillLook(it, color ?: PillColor.White) }

    /** The takes on [day] ("On each…"), by time. */
    fun dosesFor(day: DayOfWeek): List<ScheduledDose> = doses.filter { it.day == day }.sortedBy { it.time }

    /** The takes shown under "Times and amount" (not "On each…"), by time. */
    val everyDayDoses: List<ScheduledDose> get() = doses.filter { it.day == null }.sortedBy { it.time }

    val schedule: Schedule
        get() = when (repeat) {
            Repeat.Daily -> Schedule.Daily(everyDayDoses)
            Repeat.EveryFew -> Schedule.EveryDays(everyDays, everyDayDoses)
            Repeat.AsNeeded -> Schedule.AsNeeded
            Repeat.OnEach -> {
                val perDay = days.associateWith { day -> dosesFor(day).map { it.copy(day = null) } }
                val same = perDay.values.distinct().size <= 1
                // The same takes every chosen day are stored once, for all of them.
                if (same) Schedule.OnDays(days, perDay.values.firstOrNull().orEmpty())
                else Schedule.OnDays(days, doses.filter { it.day in days }.sortedWith(compareBy<ScheduledDose> { it.day }.thenBy { it.time }))
            }
        }

    /** The last day, from [start] and [forDays]. */
    val lastDay: LocalDate? get() = forDays?.let { start.plusDays(it - 1L) }

    /** Another Repeats choice; the takes follow (Daily's times copied to each day, and back). */
    fun withRepeat(next: Repeat): MedicationDraft {
        if (next == repeat) return this
        val base = if (repeat == Repeat.OnEach) days.minOrNull()?.let { day -> dosesFor(day).map { it.copy(day = null) } } else everyDayDoses
        val plain = base?.takeIf { it.isNotEmpty() } ?: listOf(DefaultDose)
        return when (next) {
            // With no day chosen yet, the takes wait without a day, for the first one picked.
            Repeat.OnEach -> copy(repeat = next, doses = if (days.isEmpty()) plain else days.flatMap { day -> plain.map { it.copy(day = day) } })
            else -> copy(repeat = next, doses = plain)
        }
    }

    /**
     * "On each…": a day on or off. A day turned on gets the takes of the first chosen day, else the waiting ones, else
     * 8:00 AM; the last day turned off leaves its takes waiting.
     */
    fun toggleDay(day: DayOfWeek): MedicationDraft {
        if (day in days) {
            val left = days - day
            return copy(days = left, doses = if (left.isEmpty()) dosesFor(day).map { it.copy(day = null) } else doses.filter { it.day != day })
        }
        val template = days.minOrNull()?.let { dosesFor(it) }?.takeIf { it.isNotEmpty() }
            ?: everyDayDoses.takeIf { it.isNotEmpty() }
            ?: listOf(DefaultDose)
        return copy(days = days + day, doses = doses.filter { it.day != null } + template.map { it.copy(day = day) })
    }

    /** "Copy to all days": [day]'s takes on every chosen day. */
    fun copyToAllDays(day: DayOfWeek): MedicationDraft {
        val takes = dosesFor(day)
        return copy(doses = days.flatMap { d -> takes.map { it.copy(day = d) } })
    }

    /** "+ Add a time" on [day] (null: every day): 4 hours after its last take, or 8:00 AM. */
    fun addTime(day: DayOfWeek?): MedicationDraft {
        val same = doses.filter { it.day == day }
        val last = same.maxOfOrNull { it.time }
        val time = if (last == null || last.hour >= 20) LocalTime.of(8, 0) else last.plusHours(4)
        return copy(doses = doses + ScheduledDose(time, same.lastOrNull()?.amount ?: 1.0, day))
    }

    /** Replaces the take [old] with [new]. */
    fun replace(old: ScheduledDose, new: ScheduledDose): MedicationDraft =
        copy(doses = doses.toMutableList().also { list -> list[list.indexOf(old)] = new })

    fun remove(dose: ScheduledDose): MedicationDraft = copy(doses = doses - dose)

    /** "Every few days" › "First take on": the next [day] from [today] (today when it is that day). */
    fun firstOn(day: DayOfWeek, today: LocalDate): MedicationDraft = copy(start = today.with(TemporalAdjusters.nextOrSame(day)))

    /** The medication to save: [medication] edited, or a new one with [id] created at [now]. */
    fun toMedication(id: ThingId, now: Instant): Medication {
        val base = medication ?: Medication(id = id, name = "", createdAt = now)
        val edited = base.copy(
            name = name.trim(),
            strength = strength.ifEmpty { null },
            form = form?.label,
            pillShape = form?.key,
            pillColor = color?.key ?: form?.let { PillColor.White.key },
        )
        return found?.let {
            edited.copy(
                source = ThingSource.Lookup,
                route = it.route,
                activeIngredient = it.activeIngredient,
                atcCode = it.atcCode,
                referenceCode = it.din,
                brand = it.brand,
                lookedUpAt = it.lookedUpAt,
            )
        } ?: edited
    }

    /** The course to save, [id] pointing at [medicationId]. */
    fun toCourse(id: RecordId, medicationId: ThingId, previous: MedicationCourse? = null): MedicationCourse = MedicationCourse(
        id = id,
        medication = medicationId,
        start = start,
        lastDay = lastDay,
        schedule = schedule,
        doseUnit = form?.let(::doseUnitFor) ?: previous?.doseUnit,
        takeWith = takeWith,
        indication = indication,
        reorderLeadDays = previous?.reorderLeadDays,
        maxPerDay = if (repeat == Repeat.AsNeeded) maxPerDay else null,
        endReason = null,
        note = note.trim().ifEmpty { null },
    )

    companion object {
        val DefaultDose = ScheduledDose(LocalTime.of(8, 0), 1.0)

        /** A draft from [medication] and the [course] it follows (editing, a dose change, taking it again), from [start]. */
        fun from(medication: Medication, course: MedicationCourse?, start: LocalDate, keepEnd: Boolean): MedicationDraft {
            val schedule = course?.schedule
            val (amount, unit) = splitStrength(medication.strength)
            val repeat = when (schedule) {
                is Schedule.OnDays -> Repeat.OnEach
                is Schedule.EveryDays -> Repeat.EveryFew
                Schedule.AsNeeded -> Repeat.AsNeeded
                else -> Repeat.Daily
            }
            val days = (schedule as? Schedule.OnDays)?.days.orEmpty()
            val takes = schedule?.doses.orEmpty()
            val doses = when {
                repeat == Repeat.AsNeeded -> listOf(DefaultDose)
                // "On each…": every take on its day; one set for all days is spread on each.
                repeat == Repeat.OnEach -> days.flatMap { day -> takes.filter { it.day == null || it.day == day }.map { it.copy(day = day) } }
                else -> takes.ifEmpty { listOf(DefaultDose) }
            }
            return MedicationDraft(
                medication = medication,
                name = medication.name,
                amount = amount,
                unit = unit,
                form = MedicationForm.fromKey(medication.pillShape) ?: MedicationForm.fromLabel(medication.form),
                color = PillColor.fromKey(medication.pillColor),
                repeat = repeat,
                days = days,
                everyDays = (schedule as? Schedule.EveryDays)?.interval ?: 2,
                doses = doses,
                takeWith = course?.takeWith ?: TakeWith.AnyTime,
                start = start,
                forDays = if (keepEnd) course?.lastDay?.let { (it.toEpochDay() - start.toEpochDay() + 1).toInt().coerceAtLeast(1) } else null,
                note = if (keepEnd) course?.note.orEmpty() else "",
                indication = course?.indication,
                maxPerDay = course?.maxPerDay,
                found = medication.takeIf { it.source == ThingSource.Lookup }?.let {
                    FoundDrug(it.route, it.activeIngredient, it.atcCode, it.referenceCode, it.lookedUpAt, it.brand)
                },
            )
        }

        /** Step 1's Health Canada result [match], picked at [now]: name, strength and form filled and locked. */
        fun fromMatch(match: DrugMatch, start: LocalDate, now: Instant): MedicationDraft {
            val (amount, unit) = splitStrength(match.strength)
            return MedicationDraft(
                name = match.ingredients,
                amount = amount,
                unit = unit,
                form = MedicationForm.fromKey(match.form) ?: MedicationForm.Other,
                start = start,
                found = FoundDrug(match.route, match.ingredients, match.atcCode, match.din, now, match.brand),
            )
        }

        /** "500 mg" → ("500", "mg"); a strength not of that kind stays whole, with no unit ("40 mg/5 mL", ""). */
        fun splitStrength(strength: String?): Pair<String, String> {
            val text = strength?.trim().orEmpty()
            if (text.isEmpty()) return "" to StrengthUnits.first()
            val match = Regex("""^([\d.,]+)\s*(\S+)$""").find(text)
            val unit = match?.groupValues?.get(2)
            return if (match != null && unit in StrengthUnits) match.groupValues[1] to unit!! else text to ""
        }
    }
}

/**
 * What a Health Canada match adds to the medication (decision "Health Canada drug lookup", 2026-12-10): the route, the
 * active ingredient(s), the ATC code, the DIN when the match was one product, when it was looked up, and the brand.
 */
data class FoundDrug(
    val route: String?,
    val activeIngredient: String?,
    val atcCode: String?,
    val din: String?,
    val lookedUpAt: Instant?,
    val brand: String? = null,
)

/** The smallest step of an amount per take: half a tablet. */
const val AmountStep = 0.5
