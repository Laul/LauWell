package com.laul.lauwell.feature.log

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.entry.EntryFields
import com.laul.lauwell.core.entry.PreviousValue
import com.laul.lauwell.core.entry.entryDayTime
import com.laul.lauwell.core.entry.isComplete
import com.laul.lauwell.core.entry.suggestedTime
import com.laul.lauwell.core.record.Measurement
import com.laul.lauwell.core.ui.components.CategoryLine
import com.laul.lauwell.core.ui.components.DateTimeRow
import com.laul.lauwell.core.ui.components.FilledButton
import com.laul.lauwell.core.ui.components.LauWellBottomSheet
import com.laul.lauwell.core.ui.components.QuietButton
import com.laul.lauwell.core.ui.components.StripDaysBack
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The quick-log sheet, for a metric already known (a Today chip, Log on its detail screen): category
 * line, title, the metric's inputs from the form engine, then the date + time row (boards H, I) and
 * Save. A new entry starts empty, on today at the current time (a quick entry is usually "now"); moved
 * to an earlier day before its time was touched, it drops that time, so a past day is never given
 * today's clock (saved untimed unless one is picked). With an [entry] the sheet edits it, prefilled
 * with its values, day and time, and adds Delete. No note.
 * Opens for [metric], closes when it becomes null.
 */
@Composable
fun LogEntrySheet(metric: MetricDefinition?, onDismiss: () -> Unit, entry: Measurement? = null) {
    val viewModel = appViewModel { LogEntryViewModel(recordRepository, Clock.systemDefaultZone()) }
    // What was last shown, kept while the sheet slides away.
    var shown by remember { mutableStateOf<Pair<MetricDefinition, Measurement?>?>(null) }
    var opening by remember { mutableIntStateOf(0) }
    LaunchedEffect(metric, entry) {
        if (metric != null) {
            shown = metric to entry
            opening++
        }
    }
    LauWellBottomSheet(visible = metric != null, onDismissRequest = onDismiss) {
        val (current, original) = shown ?: return@LauWellBottomSheet
        fun closeOnSuccess(result: AppResult<Unit>) = result.also { if (it is AppResult.Success) onDismiss() }
        key(opening) {
            val previous by remember { viewModel.previous(current, original) }.collectAsStateWithLifecycle(null)
            EntryForm(
                metric = current,
                original = original,
                previous = previous,
                today = viewModel.today(),
                now = viewModel.now(),
                onSave = { values, day, time -> closeOnSuccess(viewModel.save(current, values, day, time, original)) },
                onDelete = original?.let { { closeOnSuccess(viewModel.delete(it)) } },
            )
        }
    }
}

@Composable
private fun EntryForm(
    metric: MetricDefinition,
    original: Measurement?,
    previous: PreviousValue?,
    today: LocalDate,
    now: LocalTime,
    onSave: (Map<String, Double>, LocalDate, LocalTime?) -> AppResult<Unit>,
    onDelete: (() -> AppResult<Unit>)?,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    var values by remember { mutableStateOf(original?.values.orEmpty()) }
    val (originalDay, originalTime) = remember { original?.let { entryDayTime(it, ZoneId.systemDefault()) } ?: (today to suggestedTime(today, today, now)) }
    var day by remember { mutableStateOf(originalDay) }
    var time by remember { mutableStateOf(originalTime) }
    // A new entry's time is the current one until the user sets or clears it.
    var timeSuggested by remember { mutableStateOf(original == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xxs)) {
        CategoryLine(metric.category, "${metric.category.label} · ${metric.subCategory.label}")
        BasicText(metric.label, style = type.headline.copy(color = colors.ink))
    }
    EntryFields(metric, values, onValuesChange = { values = it }, previous = previous)
    DateTimeRow(
        day = day,
        onDayChange = {
            day = it
            if (timeSuggested) time = suggestedTime(it, today, now)
        },
        time = time,
        onTimeChange = {
            time = it
            timeSuggested = false
        },
        category = metric.category,
        today = today,
        // An older entry being edited stays reachable in the strip.
        firstDay = minOf(today.minusDays(StripDaysBack), originalDay),
    )
    error?.let { BasicText(it, style = type.caption.copy(color = colors.ink2)) }
    Column {
        FilledButton(
            text = "Save",
            onClick = { error = (onSave(values, day, time) as? AppResult.Error)?.message },
            enabled = isComplete(metric, values),
        )
        // Deleting asks once more, in place: a second dialog over the sheet would be one too many.
        onDelete?.let { delete ->
            QuietButton(
                text = if (confirmDelete) "Tap again to delete" else "Delete entry",
                onClick = {
                    if (!confirmDelete) {
                        confirmDelete = true
                    } else {
                        error = (delete() as? AppResult.Error)?.message
                    }
                },
            )
        }
    }
}
