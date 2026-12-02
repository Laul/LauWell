package com.laul.lauwell.feature.add

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.navigation.LocalLeaveGuard
import com.laul.lauwell.core.ui.components.FilledButton
import com.laul.lauwell.core.ui.components.IconAction
import com.laul.lauwell.core.ui.theme.LauWellTheme
import com.laul.lauwell.feature.tracker.Board
import com.laul.lauwell.feature.tracker.BoardCells
import com.laul.lauwell.feature.tracker.DayPanePadding
import com.laul.lauwell.feature.tracker.DaySummary
import com.laul.lauwell.feature.tracker.TrackerGroup
import com.laul.lauwell.feature.tracker.TrackerViewModel
import com.laul.lauwell.feature.tracker.WeekBoard
import com.laul.lauwell.feature.tracker.WeekBoardScreen
import com.laul.lauwell.feature.tracker.WeekSwitcher
import com.laul.lauwell.feature.tracker.boardWidth
import com.laul.lauwell.feature.tracker.dayPaneBackground
import com.laul.lauwell.feature.tracker.weekDates
import java.time.Clock
import java.time.LocalDate

/**
 * Add records on the open Fold (board O) when opened from Today's "+" or a metric's detail: the
 * Tracker week board in add mode, beside the nav rail. From a detail, [metric] starts added on today.
 * × leaves with [onClose] (back where it was opened); Save with [onSaved] (the Tracker week board). The Tracker week view's
 * own "+" switches its board in place instead (TrackerScreen).
 */
@Composable
fun AddRecordsWideScreen(from: AddFrom, metric: MetricId?, onClose: () -> Unit, onSaved: () -> Unit) {
    val tracker = appViewModel {
        TrackerViewModel(toggleRepository, displayPreferences, dailySummaries, healthSync, dayHistory, Clock.systemDefaultZone())
    }
    // Same ViewModel as the phone's AddRecordsScreen on this route: what was added survives folding.
    val viewModel = appViewModel { AddRecordsViewModel(toggleRepository, recordRepository, Clock.systemDefaultZone(), from) }
    val groups by tracker.groups.collectAsStateWithLifecycle()
    val board by tracker.board.collectAsStateWithLifecycle()
    LaunchedEffect(metric) { metric?.let(viewModel::preselect) }
    WeekBoardScreen(
        groups = groups,
        board = board,
        onMoveWeek = tracker::moveWeek,
        onOpenMetric = {},
        onOpenSettings = {},
        add = viewModel,
        onShowDay = tracker::showDay,
        onCloseAdd = onClose,
        onSavedAdd = onSaved,
    )
}

/**
 * The week board in add mode (boards N, I). Left: search, the week, and the table, where "+" on a
 * cell of a metric you log by hand always adds another card on that day; a cell counts its cards, and
 * its × or a long-press removes them (asking first when one holds a value). Right: the Tracker's day
 * pane for the [selected] day (what is already recorded), then the cards, newest day first, and
 * "Save N entries". The table and the cards stay in sync: a day picked in a card's strip moves its
 * count and selects that day, sliding the table there ([onShowDay]) when it is outside the 7 days
 * shown. × ([onClose]) asks first when a card holds a value; once saved, [onSaved].
 */
@Composable
internal fun AddRecordsBoard(
    groups: List<TrackerGroup>?,
    board: WeekBoard?,
    selected: Int,
    onSelect: (Int) -> Unit,
    onMoveWeek: (Int) -> Unit,
    onShowDay: (LocalDate) -> Unit,
    viewModel: AddRecordsViewModel,
    onClose: () -> Unit,
    onSaved: () -> Unit = onClose,
) {
    val colors = LauWellTheme.colors
    val spacing = LauWellTheme.spacing
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val values by viewModel.values.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    // A leave that would drop entered values waits here until confirmed.
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    // A day picked in a card's strip, selected in the table once the table shows it.
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(board?.end, picked) {
        val day = picked ?: return@LaunchedEffect
        val index = board?.let { weekDates(it.end).indexOf(day) } ?: -1
        if (index >= 0) {
            onSelect(index)
            picked = null
        }
    }

    val leave = {
        viewModel.restart()
        onClose()
    }
    val close = { if (values.isEmpty()) leave() else confirm = "Closing clears the values in your cards." to leave }
    BackHandler(onBack = close)
    // A tab picked in the rail asks first too, while a card holds a value.
    val guard = LocalLeaveGuard.current
    val hasValues = values.isNotEmpty()
    DisposableEffect(guard, hasValues) {
        val ask: (() -> Unit) -> Unit = { proceed ->
            confirm = "Leaving clears the values in your cards." to {
                viewModel.restart()
                proceed()
            }
        }
        if (hasValues) guard.hold(ask)
        onDispose { guard.release(ask) }
    }

    Column(Modifier.fillMaxSize().background(colors.bg)) {
        AddHeader(onClose = close)
        if (groups == null || board == null) return@Column
        val shownGroups = filterGroups(groups, query)
        val metrics = groups.flatMap { it.metrics }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // The same columns as the week board's charts (boardWidth).
            val boardColumn = boardWidth(maxWidth)
            Row(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(boardColumn)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(start = spacing.lg, end = spacing.lg, bottom = spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    SearchField(query, viewModel::setQuery)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { WeekSwitcher(board, onMoveWeek) }
                    if (shownGroups.isEmpty()) {
                        BasicText("No metric matches “${query.trim()}”.", style = LauWellTheme.typography.body.copy(color = colors.ink2))
                    } else {
                        Board(
                            groups = shownGroups,
                            board = board,
                            selected = selected,
                            onSelect = onSelect,
                            onOpenMetric = null,
                            cells = BoardCells(
                                count = { metric, day -> count(cards, Cell(metric, day)) },
                                onAdd = { metric, day -> viewModel.addCard(Cell(metric.id, day)) },
                                onRemove = { metric, day ->
                                    val cell = Cell(metric.id, day)
                                    val held = cards.any { it.cell == cell && !values[it.id].isNullOrEmpty() }
                                    if (!held) viewModel.removeCell(cell)
                                    else confirm = "Removing ${metric.label} on that day clears the values in its cards." to { viewModel.removeCell(cell) }
                                },
                            ),
                        )
                        BasicText(
                            "Tap + to add a card · tap × or long-press to remove them",
                            style = LauWellTheme.typography.caption.copy(color = colors.ink2),
                        )
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().dayPaneBackground()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(DayPanePadding),
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        DaySummary(metrics, board, selected, recordedOnly = true)
                        SelectedLine(cards.size, onClear = {
                            if (values.isEmpty()) viewModel.clear() else confirm = "Clearing removes every card and its values." to viewModel::clear
                        })
                        error?.let { BasicText(it, style = LauWellTheme.typography.caption.copy(color = colors.ink2)) }
                        if (cards.isEmpty()) {
                            BasicText(
                                "Tap + in the table to add a metric on that day.",
                                style = LauWellTheme.typography.body.copy(color = colors.ink2),
                            )
                        } else {
                            EntryCards(cardOrder(cards), values, viewModel, onDayPicked = { day ->
                                picked = day
                                onShowDay(day)
                            })
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(LauWellTheme.strokes.hairline).background(colors.panelLine))
                    Box(Modifier.fillMaxWidth().padding(horizontal = DayPanePadding, vertical = spacing.sm)) {
                        if (cards.isEmpty()) {
                            FilledButton("Select one or more cells", onClick = {}, enabled = false)
                        } else {
                            SaveButton(
                                filled(cards, values).size,
                                viewModel,
                                onSaved = {
                                    viewModel.restart()
                                    onSaved()
                                },
                                onError = { error = it },
                            )
                        }
                    }
                }
            }
        }
    }
    DiscardSheet(
        visible = confirm != null,
        detail = confirm?.first.orEmpty(),
        onDiscard = {
            val action = confirm?.second
            confirm = null
            action?.invoke()
        },
        onKeep = { confirm = null },
    )
}

/** The add mode header (board N): "Add records", and × to close. */
@Composable
private fun AddHeader(onClose: () -> Unit) {
    val spacing = LauWellTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = spacing.lg, end = spacing.xs, top = spacing.xs, bottom = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            "Add records",
            style = LauWellTheme.typography.headline.copy(color = LauWellTheme.colors.ink),
            maxLines = 1,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        IconAction(R.drawable.ic_close, "Close", onClose)
    }
}

/** "SELECTED · 2" and, with something added, "Clear". */
@Composable
private fun SelectedLine(count: Int, onClear: () -> Unit) {
    val colors = LauWellTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SmallLabel("Selected · $count")
        Spacer(Modifier.weight(1f))
        if (count > 0) {
            BasicText(
                "Clear",
                style = LauWellTheme.typography.control.copy(fontWeight = FontWeight.SemiBold, color = colors.ink),
                modifier = Modifier
                    .clip(LauWellTheme.shapes.control)
                    .clickable(role = Role.Button, onClick = onClear)
                    .padding(horizontal = LauWellTheme.spacing.xs, vertical = 6.dp),
            )
        }
    }
}

/**
 * The table's rows for [query]: every row while it is blank, else the metrics it finds (names and
 * aliases, as the phone's search), in their place in the table; categories left empty go.
 */
internal fun filterGroups(groups: List<TrackerGroup>, query: String): List<TrackerGroup> {
    if (query.isBlank()) return groups
    val found = searchMetrics(query, groups.flatMap { it.metrics }).map { it.metric.id }.toSet()
    return groups.mapNotNull { group ->
        group.metrics.filter { it.id in found }.takeIf { it.isNotEmpty() }?.let { TrackerGroup(group.category, it) }
    }
}
