package com.laul.lauwell.feature.care

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.laul.lauwell.core.catalog.ToggleKey
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.common.clockTime
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.medication.MedicationDay
import com.laul.lauwell.core.medication.MedicationRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

/** What the Care cards show (design board 5): for now the Medications one, from today's doses. */
class CareViewModel(medications: MedicationRepository, private val clock: Clock) : ViewModel() {
    private val today = LocalDate.now(clock)

    val content: StateFlow<Map<CareSection, CareCardContent>> =
        combine(medications.medications(), medications.days(today, today)) { all, days ->
            val any = (all as? AppResult.Success)?.data?.any { it.current(today) != null } == true
            val day = (days as? AppResult.Success)?.data?.firstOrNull()
            if (!any || day == null) emptyMap() else mapOf(CareSection.Medications to medicationsCard(day, LocalDateTime.now(clock)))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
}

/**
 * The Medications card on [day] at [now]: "{2} of {5} taken today" with its bar and the next dose to take, or, with
 * nothing scheduled that day, the as-needed ones.
 */
fun medicationsCard(day: MedicationDay, now: LocalDateTime): CareCardContent {
    val total = day.slots.size
    if (total == 0) {
        return CareCardContent(if (day.asNeeded.isEmpty()) "Nothing due today" else "Only as needed today")
    }
    val taken = day.takenCount
    val next = day.next(now).firstOrNull()
    return CareCardContent(
        summary = "{$taken} of {$total} taken today",
        progress = taken.toFloat() / total,
        progressDescription = "$taken of $total taken",
        footer = when {
            next != null -> "Next · ${next.medication.label} · {${clockTime(next.scheduledFor)}}"
            taken == total -> "All done for today"
            else -> null
        },
    )
}

/** The Care tab with its cards' content, for the nav host. */
@Composable
fun CareRoute(onOpenSettings: () -> Unit, onOpen: Map<CareSection, () -> Unit>, switchedOff: Set<ToggleKey> = emptySet()) {
    val viewModel = appViewModel { CareViewModel(medicationRepository, Clock.systemDefaultZone()) }
    val content by viewModel.content.collectAsStateWithLifecycle()
    CareScreen(onOpenSettings = onOpenSettings, onOpen = onOpen, content = content, switchedOff = switchedOff)
}
