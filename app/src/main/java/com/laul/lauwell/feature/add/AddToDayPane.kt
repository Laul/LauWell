package com.laul.lauwell.feature.add

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.ui.components.IconAction
import com.laul.lauwell.core.ui.components.LauWellIcon
import com.laul.lauwell.core.ui.components.LocalAddRecords
import com.laul.lauwell.core.ui.components.SelectChip
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "Add to this day" (design board H3), in place of a metric's detail on the open Fold, opened by the
 * Tracker header's "+": the metric on screen is ticked (when you can log it), the others you can log are one tap away, "All metrics…" opens Add records,
 * and one card per ticked metric saves together. Entries are taken now (no time field, board K).
 * Closes with [onClose], asking first when a card holds a value, and once saved.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddToDayPane(metric: MetricDefinition, onClose: () -> Unit) {
    val viewModel = appViewModel(key = "add-to-day:${metric.id.value}") {
        AddRecordsViewModel(toggleRepository, recordRepository, Clock.systemDefaultZone(), AddFrom.Tracker, listOfNotNull(metric.id.takeIf { metric.canLog }))
    }
    val loggable by viewModel.loggable.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val values by viewModel.values.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val openAddRecords = LocalAddRecords.current

    val leave = {
        viewModel.restart()
        onClose()
    }
    val close = { if (values.isEmpty()) leave() else confirmDiscard = true }
    BackHandler(onBack = close)

    ScreenWithBottomButton(
        title = "Add to this day",
        eyebrow = "${LocalDate.now().format(PaneDayFormat)} · Today",
        leading = { IconAction(R.drawable.ic_close, "Close", close) },
        button = { SaveButton(filled(selected, values).size, viewModel, onSaved = leave, onError = { error = it }) },
    ) {
        // The ticked metrics first, in the cards' order, then the rest you can log.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs),
        ) {
            val chips = selected.mapNotNull { id -> loggable.find { it.id == id } } + loggable.filter { it.id !in selected }
            chips.forEach { chip ->
                SelectChip(chip.label, chip.id in selected, { viewModel.toggleSelected(chip.id) }, chip.category)
            }
            if (openAddRecords != null) AllMetricsChip(onClick = openAddRecords)
        }
        error?.let { BasicText(it, style = LauWellTheme.typography.caption.copy(color = LauWellTheme.colors.ink2)) }
        if (selected.isEmpty()) {
            BasicText("Tick a metric to log it.", style = LauWellTheme.typography.body.copy(color = LauWellTheme.colors.ink2))
        } else {
            EntryCards(selected, values, viewModel)
        }
    }
    DiscardSheet(
        visible = confirmDiscard,
        detail = "Closing clears the values in your cards.",
        onDiscard = {
            confirmDiscard = false
            leave()
        },
        onKeep = { confirmDiscard = false },
    )
}

/** "All metrics…": the way out to the full picker (search, every category). */
@Composable
private fun AllMetricsChip(onClick: () -> Unit) {
    val colors = LauWellTheme.colors
    val shape = LauWellTheme.shapes.field
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(shape)
            .border(LauWellTheme.strokes.control, colors.lineSoft, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        LauWellIcon(R.drawable.ic_search, contentDescription = null, tint = colors.ink2, size = 17.dp)
        BasicText(
            "All metrics…",
            style = LauWellTheme.typography.item.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = colors.ink2),
            maxLines = 1,
        )
    }
}

private val PaneDayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
