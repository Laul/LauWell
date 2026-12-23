package com.laul.lauwell.feature.medications

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.medication.DoseOutcome
import com.laul.lauwell.core.medication.DoseSlot
import com.laul.lauwell.core.medication.DoseState
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.planDays
import com.laul.lauwell.core.record.RecordId
import com.laul.lauwell.core.thing.ThingId
import com.laul.lauwell.core.ui.components.DoseChoice
import com.laul.lauwell.core.ui.components.DoseTimeSheet
import com.laul.lauwell.core.ui.components.DoseTimelineRow
import com.laul.lauwell.core.ui.components.RailPosition
import com.laul.lauwell.core.ui.components.SectionHeader
import com.laul.lauwell.core.ui.components.takenText
import com.laul.lauwell.core.ui.theme.LauWellTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The History tab of Care › Medications (design board 9), live. A name opens its medication ([onOpen]). */
@Composable
internal fun MedicationHistoryTab(onOpen: (ThingId) -> Unit, modifier: Modifier = Modifier) {
    val viewModel = appViewModel { MedicationHistoryViewModel(medicationRepository, Clock.systemDefaultZone()) }
    val history by viewModel.history.collectAsStateWithLifecycle()
    HistoryContent(history, viewModel::now, viewModel::record, viewModel::recordAt, viewModel::loadMore, onOpen, modifier)
}

/** What the list holds, flat: a day's header, then its rows. [date] says which day an item belongs to. */
private sealed interface HistoryItem {
    val date: LocalDate
    val key: String

    data class Header(val day: HistoryDay) : HistoryItem {
        override val date: LocalDate get() = day.date
        override val key: String get() = "d${day.date}"
    }

    data class Dose(val row: HistoryRow, override val date: LocalDate, val position: RailPosition, val index: Int) : HistoryItem {
        override val key: String get() = "r$date-$index"
    }
}

private fun items(days: List<HistoryDay>): List<HistoryItem> = days.flatMap { day ->
    listOf(HistoryItem.Header(day)) + day.rows.mapIndexed { i, row ->
        val position = when {
            day.rows.size == 1 -> RailPosition.Only
            i == 0 -> RailPosition.First
            i == day.rows.lastIndex -> RailPosition.Last
            else -> RailPosition.Middle
        }
        HistoryItem.Dose(row, day.date, position, i)
    }
}

/**
 * The week strip (the week of the day at the top of the list), then each day: its header with the count line, and
 * its timeline. Tapping a day of the strip scrolls to it; older weeks load as the list nears its end ([onLoadMore]).
 */
@Composable
private fun HistoryContent(
    history: AppResult<HistoryState>?,
    now: () -> LocalDateTime,
    onChoice: (DoseSlot, DoseChoice) -> Unit,
    onAnotherTime: (DoseSlot, LocalDateTime) -> Unit,
    onLoadMore: () -> Unit,
    onOpen: (ThingId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LauWellTheme.spacing
    var pickTime by remember { mutableStateOf<DoseSlot?>(null) }
    Column(modifier.fillMaxSize()) {
        when (history) {
            null, AppResult.Loading -> Unit
            is AppResult.Error -> Note(history.message ?: "Couldn't read your doses", Modifier.padding(horizontal = spacing.lg, vertical = spacing.md))
            is AppResult.Success -> {
                val state = history.data
                val today = remember { now().toLocalDate() }
                if (state.days.isEmpty()) {
                    Note("No doses yet.", Modifier.padding(horizontal = spacing.lg, vertical = spacing.md))
                    return@Column
                }
                val list = remember(state) { items(state.days) }
                val listState = rememberLazyListState()
                val scope = rememberCoroutineScope()
                val shown by remember(list) { derivedStateOf { list.getOrNull(listState.firstVisibleItemIndex)?.date ?: today } }
                WeekStrip(
                    selected = shown,
                    today = today,
                    onSelect = { day ->
                        // The day's header, or the next older day with doses.
                        val index = list.indexOfFirst { it is HistoryItem.Header && !it.date.isAfter(day) }
                        if (index >= 0) scope.launch { listState.animateScrollToItem(index) } else onLoadMore()
                    },
                    modifier = Modifier.padding(start = spacing.lg, end = spacing.lg, top = spacing.lg),
                )
                LoadMoreAtEnd(listState, list.size, onLoadMore)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = spacing.lg, end = spacing.lg, top = spacing.lg, bottom = spacing.lg),
                ) {
                    items(list, key = { it.key }) { item ->
                        when (item) {
                            is HistoryItem.Header -> DayHeader(item.day, Modifier.padding(top = if (item === list.first()) 0.dp else spacing.lg, bottom = 6.dp))
                            is HistoryItem.Dose -> HistoryDoseRow(item, now, onOpen) { slot, choice ->
                                if (choice == DoseChoice.AnotherTime) pickTime = slot else onChoice(slot, choice)
                            }
                        }
                    }
                    if (!state.hasMore) {
                        item(key = "start") {
                            Note("Since ${dayText(state.from, today)}", Modifier.padding(top = spacing.lg))
                        }
                    }
                }
            }
        }
    }
    val picking = pickTime
    DoseTimeSheet(picking?.scheduledFor, picking?.medication?.name.orEmpty(), picking?.medication?.strength, now, onDismiss = { pickTime = null }) { at ->
        pickTime = null
        if (picking != null) onAnotherTime(picking, at)
    }
}

/** Asks for older weeks once the last few items are in view. */
@Composable
private fun LoadMoreAtEnd(state: LazyListState, count: Int, onLoadMore: () -> Unit) {
    val load by rememberUpdatedState(onLoadMore)
    LaunchedEffect(state, count) {
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= count - LoadAhead }
            .distinctUntilChanged()
            .filter { it }
            .collect { load() }
    }
}

/** "SATURDAY 5 DECEMBER" on the ink rule, "3 on time · 2 late" on its right (numbers in Mono, late in amber). */
@Composable
private fun DayHeader(day: HistoryDay, modifier: Modifier = Modifier) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    SectionHeader(day.date.format(DayHeaderFormat), modifier, trailing = {
        if (day.hasScheduled) {
            val mono = type.metricSmall.copy(fontSize = 14.sp)
            BasicText(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontFamily = mono.fontFamily, fontWeight = mono.fontWeight, color = colors.ink)) { append("${day.onTime}") }
                    append(" on time · ")
                    withStyle(SpanStyle(fontFamily = mono.fontFamily, fontWeight = mono.fontWeight, color = colors.dose.late)) { append("${day.late}") }
                    append(" late")
                },
                style = type.body.copy(fontSize = 14.sp, color = colors.ink2),
                maxLines = 1,
            )
        }
    })
}

@Composable
private fun HistoryDoseRow(item: HistoryItem.Dose, now: () -> LocalDateTime, onOpen: (ThingId) -> Unit, onChoice: (DoseSlot, DoseChoice) -> Unit) {
    when (val row = item.row) {
        is HistoryRow.Scheduled -> {
            val slot = row.slot
            DoseTimelineRow(
                scheduled = slot.scheduledFor,
                name = slot.medication.name,
                strength = slot.medication.strength.orEmpty(),
                state = slot.state,
                takenAt = slot.taken?.takenText(),
                position = item.position,
                onChoice = if (canRecord(slot, now())) ({ choice -> onChoice(slot, choice) }) else null,
                showNow = canRecordNow(slot, now()),
                onOpen = { onOpen(slot.medication.id) },
                now = now,
            )
        }
        is HistoryRow.AsNeeded -> DoseTimelineRow(
            scheduled = row.take.time,
            name = row.medication.name,
            strength = row.medication.strength.orEmpty(),
            state = DoseState.OnTime,
            takenAt = null,
            position = item.position,
            asNeeded = true,
            onOpen = { onOpen(row.medication.id) },
        )
    }
}

/**
 * The seven days of [selected]'s week, Monday first (board 9): the letter over the date, the day shown at the top of
 * the list filled in ink. Days after [today] can't be picked.
 */
@Composable
private fun WeekStrip(selected: LocalDate, today: LocalDate, onSelect: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val start = weekStart(selected)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (0L..6L).map { start.plusDays(it) }.forEach { day ->
            val isSelected = day == selected
            val future = day.isAfter(today)
            val ink = if (isSelected) colors.bg else colors.ink
            Column(
                Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(LauWellTheme.shapes.chip)
                    .background(if (isSelected) colors.ink else colors.bg)
                    .selectable(selected = isSelected, enabled = !future, role = Role.Tab) { onSelect(day) }
                    .alpha(if (future) 0.4f else 1f)
                    .semantics { contentDescription = day.format(StripDescription).let { if (day == today) "Today, $it" else it } },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                BasicText(day.format(LetterFormat).take(1), style = type.control.copy(fontSize = 11.5.sp, lineHeight = 14.sp, color = ink.copy(alpha = 0.8f)))
                BasicText("${day.dayOfMonth}", style = type.metricSmall.copy(fontSize = 16.sp, lineHeight = 20.sp, color = ink))
            }
        }
    }
}

private const val LoadAhead = 8
private val DayHeaderFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val StripDescription = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val LetterFormat = DateTimeFormatter.ofPattern("EEEEE", Locale.ENGLISH)

// Previews ---------------------------------------------------------------------------------------------------------

private fun sampleHistory(): HistoryState {
    val today = Samples.today
    val doses = buildList {
        fun taken(course: String, med: String, day: LocalDate, h: Int, atH: Int, atM: Int = 0) =
            add(DoseTaken(RecordId("d$course$day$h"), RecordId(course), ThingId(med), day.atTime(h, 0), DoseOutcome.Taken, day.atTime(atH, atM)))
        taken("c1", "m1", today, 8, 8, 5)
        taken("c2", "m2", today, 8, 9, 20)
        taken("c3", "m3", today, 20, 20)
        add(DoseTaken(RecordId("s"), RecordId("c2"), ThingId("m2"), today.atTime(20, 0), DoseOutcome.Skipped, null))
        add(DoseTaken(RecordId("p"), RecordId("c8"), ThingId("m8"), null, DoseOutcome.Taken, today.atTime(14, 10)))
        add(DoseTaken(RecordId("y"), RecordId("c6"), ThingId("m6"), today.minusDays(1).atTime(20, 0), DoseOutcome.Taken, today.atTime(9, 30)))
    }
    val days = planDays(today.minusDays(2), today, Samples.all, doses)
    return HistoryState(historyDays(days, today), today.minusDays(2), hasMore = false)
}

@Preview(name = "History light", widthDp = 390, heightDp = 844)
@Preview(name = "History dark", widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HistoryPreview() {
    LauWellTheme {
        Column(Modifier.fillMaxSize().background(LauWellTheme.colors.bg)) {
            HistoryContent(AppResult.Success(sampleHistory()), { Samples.today.atTime(21, 0) }, { _, _ -> }, { _, _ -> }, {}, {})
        }
    }
}
