package com.laul.lauwell.feature.tracker

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.summary.WeekRow
import com.laul.lauwell.core.summary.ago
import com.laul.lauwell.core.ui.components.AppHeader
import com.laul.lauwell.core.ui.components.CategoryDot
import com.laul.lauwell.core.ui.components.IconAction
import com.laul.lauwell.core.ui.components.LauWellIcon
import com.laul.lauwell.core.ui.components.MiniChart
import com.laul.lauwell.core.ui.components.MiniChartDays
import com.laul.lauwell.core.ui.components.Panel
import com.laul.lauwell.core.ui.components.PanelDivider
import com.laul.lauwell.core.ui.theme.LauWellTheme
import com.laul.lauwell.feature.add.AddRecordsBoard
import com.laul.lauwell.feature.add.AddRecordsViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Tracker on a wide window (the Fold open; design v03 18b, from 16c): the week board on the left,
 * every metric on one shared 7-day axis, and the day pane on the right with everything logged on the
 * selected day. Tapping a metric (its name on the board, or its row in the day pane) opens its detail.
 * The header keeps Tracker's title, search and gear; the week and its arrows take the toolbar row.
 * Medications join the day pane with their feature.
 *
 * With [add] set, the same screen is in add mode (Add records on the open Fold, board N): the charts
 * become dots and "+" cells, and the cards take the right side; the week and the selected day stay.
 * [onCloseAdd] leaves add mode (×), [onSavedAdd] once saved (by default the same); [onShowDay] slides the
 * board to a day a card picked outside the 7 days shown (board I).
 */
@Composable
internal fun WeekBoardScreen(
    groups: List<TrackerGroup>?,
    board: WeekBoard?,
    onMoveWeek: (Int) -> Unit,
    onOpenMetric: (MetricId) -> Unit,
    onOpenSettings: () -> Unit,
    add: AddRecordsViewModel? = null,
    onShowDay: (LocalDate) -> Unit = {},
    onCloseAdd: () -> Unit = {},
    onSavedAdd: () -> Unit = onCloseAdd,
) {
    val spacing = LauWellTheme.spacing
    // The selected day, as an index in the week (the last = the week's end); today at first.
    var selected by rememberSaveable { mutableIntStateOf(MiniChartDays - 1) }
    if (add != null) {
        AddRecordsBoard(groups, board, selected, onSelect = { selected = it }, onMoveWeek, onShowDay, add, onClose = onCloseAdd, onSaved = onSavedAdd)
        return
    }
    Column(Modifier.fillMaxSize()) {
        AppHeader(title = "Tracker", onOpenSettings = onOpenSettings) {
            Spacer(Modifier.weight(1f))
            board?.let { WeekSwitcher(it, onMoveWeek) }
        }
        if (groups == null || board == null) return@Column
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Same split as add mode, so "+" changes the content, not the columns.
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
                    Board(groups, board, selected, onSelect = { selected = it }, onOpenMetric = onOpenMetric)
                    BasicText(
                        text = "Tap a day to see everything logged on it. Rows share one time axis, so patterns line up vertically.",
                        style = LauWellTheme.typography.caption.copy(color = LauWellTheme.colors.ink2),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .dayPaneBackground()
                        .verticalScroll(rememberScrollState())
                        .padding(DayPanePadding),
                ) {
                    DaySummary(groups.flatMap { it.metrics }, board, selected, onOpenMetric = onOpenMetric)
                }
            }
        }
    }
}

/** "‹ 10 – 16 Oct ›": the week shown; the forward arrow is off on the current week. */
@Composable
internal fun WeekSwitcher(board: WeekBoard, onMoveWeek: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconAction(R.drawable.ic_chevron_left, "Previous week", onClick = { onMoveWeek(-1) })
        BasicText(
            text = weekLabel(board.end),
            style = LauWellTheme.typography.control.copy(color = LauWellTheme.colors.ink),
            maxLines = 1,
        )
        IconAction(R.drawable.ic_chevron_right, "Next week", onClick = { onMoveWeek(1) }, enabled = !board.isCurrent)
    }
}

/**
 * Add mode's cells on the board (boards N, I): how many cards a metric has on a day; "+" on a cell
 * you can log adds another ([onAdd]); its × or a long-press removes them all ([onRemove]).
 */
internal class BoardCells(
    val count: (MetricId, LocalDate) -> Int,
    val onAdd: (MetricDefinition, LocalDate) -> Unit,
    val onRemove: (MetricDefinition, LocalDate) -> Unit,
)

/**
 * The board: a "Metric" column, then one column per day, as wide as the room allows. The selected
 * day's column is shaded behind every row; tapping a day header or a lane selects that day. Each
 * lane is the metric's 7-day chart, or with [cells] (add mode) one cell per day: a dot when
 * recorded, a "+" to add a card, a count ring once it has some. Metric names open the detail only with
 * [onOpenMetric]. When the 7 days move (the week arrows, a card's day far off), the days slide in
 * from that side rather than jump.
 */
@Composable
internal fun Board(
    groups: List<TrackerGroup>,
    board: WeekBoard,
    selected: Int,
    onSelect: (Int) -> Unit,
    onOpenMetric: ((MetricId) -> Unit)?,
    cells: BoardCells? = null,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val dates = weekDates(board.end)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val column = (maxWidth - MetricColumnWidth) / MiniChartDays
        val slideX = rememberDaySlide(board.end, with(LocalDensity.current) { column.toPx() })
        Column(
            Modifier.drawBehind {
                val inset = 2.dp.toPx()
                drawRoundRect(
                    color = colors.surface2,
                    topLeft = Offset((MetricColumnWidth + column * selected).toPx() + inset, 0f),
                    size = Size(column.toPx() - 2 * inset, size.height),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
            },
        ) {
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .drawBehind {
                        val rule = 2.dp.toPx()
                        drawLine(colors.line, Offset(0f, size.height - rule / 2), Offset(size.width, size.height - rule / 2), rule)
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "METRIC",
                    style = type.label.copy(color = colors.ink),
                    modifier = Modifier.width(MetricColumnWidth),
                )
                DayLanes(column, slideX) {
                    dates.forEachIndexed { index, date ->
                        DayHeader(date, index == selected, Modifier.width(column).clickable(role = Role.Tab) { onSelect(index) })
                    }
                }
            }
            groups.forEach { group ->
                Row(
                    modifier = Modifier.height(32.dp).padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    CategoryDot(colors.forCategory(group.category).fg)
                    BasicText(
                        text = group.category.label.uppercase(),
                        style = type.label.copy(color = colors.ink2),
                        maxLines = 1,
                        modifier = Modifier.semantics { heading() },
                    )
                    // Add mode: how many cells of this category are added this week.
                    val added = cells?.let { c -> group.metrics.sumOf { metric -> dates.sumOf { c.count(metric.id, it) } } } ?: 0
                    if (added > 0) CountBadge(added, colors.forCategory(group.category).fg)
                }
                group.metrics.forEach { metric ->
                    BoardRow(metric, board.rows[metric.id], dates, column, slideX, onSelect, onOpenMetric, cells)
                }
            }
        }
    }
}

@Composable
private fun DayHeader(date: LocalDate, selected: Boolean, modifier: Modifier) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val color = if (selected) colors.ink else colors.ink2
    val weight = if (selected) FontWeight.Bold else null
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        BasicText(text = date.format(DayLetter).take(1), style = type.label.copy(color = color, fontWeight = weight))
        BasicText(text = date.dayOfMonth.toString(), style = type.caption.copy(color = color, fontFamily = type.metric.fontFamily, fontWeight = weight))
    }
}

/**
 * The day columns' horizontal shift while 7 days slide in: from where the days stood before (up to a
 * whole board width) to 0. Read in a graphics layer, so sliding only redraws.
 */
@Composable
private fun rememberDaySlide(end: LocalDate, columnPx: Float): () -> Float {
    val last = remember { arrayOf(end) }
    val days = remember(end) { ChronoUnit.DAYS.between(last[0], end).coerceIn(-MiniChartDays.toLong(), MiniChartDays.toLong()) }
    SideEffect { last[0] = end }
    val progress = remember(end) { Animatable(if (days == 0L) 0f else 1f) }
    LaunchedEffect(end) { progress.animateTo(0f, tween(SlideMillis)) }
    return { days * columnPx * progress.value }
}

/** The day columns of a board row, clipped, shifted by [slideX] while they slide. */
@Composable
private fun DayLanes(column: Dp, slideX: () -> Float, content: @Composable () -> Unit) {
    Box(Modifier.width(column * MiniChartDays).fillMaxHeight().clipToBounds()) {
        Row(Modifier.fillMaxHeight().graphicsLayer { translationX = slideX() }, verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/** A small count in the category colour, after a category's name ("2" cells added). */
@Composable
private fun CountBadge(count: Int, color: Color) {
    BasicText(
        count.toString(),
        style = LauWellTheme.typography.metricSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LauWellTheme.colors.bg),
        modifier = Modifier
            .clip(LauWellTheme.shapes.field)
            .background(color)
            .padding(horizontal = LauWellTheme.spacing.xs, vertical = 1.dp),
    )
}

/** One metric: icon, name and latest value (tap: its detail), then its week across the day columns: its chart, or add mode's [cells]. */
@Composable
private fun BoardRow(
    metric: MetricDefinition,
    row: WeekRow?,
    dates: List<LocalDate>,
    column: Dp,
    slideX: () -> Float,
    onSelect: (Int) -> Unit,
    onOpenMetric: ((MetricId) -> Unit)?,
    cells: BoardCells?,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val fg = colors.forCategory(metric.category).fg
    Row(
        modifier = Modifier
            .height(46.dp)
            .drawBehind {
                drawLine(colors.lineSoft, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .width(MetricColumnWidth)
                .fillMaxHeight()
                .then(if (onOpenMetric != null) Modifier.clickable(role = Role.Button) { onOpenMetric(metric.id) } else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LauWellIcon(icon = metric.icon, contentDescription = null, tint = fg, size = 18.dp)
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = metric.label,
                    style = type.control.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = row?.latest ?: "—",
                    style = type.caption.copy(color = colors.ink2, fontFamily = type.metric.fontFamily),
                    maxLines = 1,
                )
            }
        }
        if (cells != null) {
            val today = LocalDate.now()
            DayLanes(column, slideX) {
                dates.forEachIndexed { index, date ->
                    BoardCell(
                        metric = metric,
                        date = date,
                        recorded = row?.days?.getOrNull(index) != null,
                        count = cells.count(metric.id, date),
                        isToday = date == today,
                        onSelect = { onSelect(index) },
                        onAdd = { cells.onAdd(metric, date) },
                        onRemove = { cells.onRemove(metric, date) },
                        modifier = Modifier.width(column).fillMaxHeight(),
                    )
                }
            }
            return@Row
        }
        DayLanes(column, slideX) {
            Box(
                Modifier
                    .width(column * MiniChartDays)
                    .height(30.dp)
                    .pointerInput(column) {
                        detectTapGestures { onSelect((it.x / column.toPx()).toInt().coerceIn(0, MiniChartDays - 1)) }
                    },
            ) {
                row?.chart?.let { MiniChart(data = it, color = fg, modifier = Modifier.fillMaxSize()) }
            }
        }
    }
}

/**
 * One day of a metric in add mode (boards N, I): a dot when recorded (today's in the category colour,
 * the others in its stroke), a small grey "+" when not, and once it has cards their count in a ring
 * with a × badge. On a metric you log by hand a tap adds another card on that day ([onAdd]); the ×
 * or a long-press removes them all ([onRemove]). A tap also selects the day. Sensor metrics only
 * show their dots.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoardCell(
    metric: MetricDefinition,
    date: LocalDate,
    recorded: Boolean,
    count: Int,
    isToday: Boolean,
    onSelect: () -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LauWellTheme.colors
    val color = colors.forCategory(metric.category)
    val haptics = LocalHapticFeedback.current
    val canAdd = metric.canLog
    val day = date.format(CellDay)
    val description = buildString {
        append(metric.label)
        append(if (recorded) ", recorded on $day" else ", not logged on $day")
        if (count > 0) append(if (count == 1) ", 1 card added" else ", $count cards added")
    }
    Box(
        modifier = modifier
            .combinedClickable(
                role = Role.Button,
                onClickLabel = if (canAdd) "Add a card" else "Show this day",
                onLongClickLabel = if (count > 0) "Remove its cards" else null,
                onLongClick = if (count > 0) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRemove()
                    }
                } else null,
            ) {
                if (canAdd) onAdd()
                onSelect()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        when {
            count > 0 -> CountRing(count, color.fg, color.tint)
            recorded -> CategoryDot(if (isToday) color.fg else color.stroke)
            canAdd -> LauWellIcon(R.drawable.ic_add, contentDescription = null, tint = colors.ink2, size = 14.dp)
        }
        // On the ring's corner, inside the cell, so the last day's × is not clipped by the lanes.
        if (count > 0) RemoveBadge(onRemove, Modifier.offset(x = BadgeShift, y = -BadgeShift))
    }
}

/** A cell's cards: their count in mono, in a tinted ring of the category colour. */
@Composable
private fun CountRing(count: Int, fg: Color, tint: Color) {
    Box(
        Modifier.size(AddedRing).clip(CircleShape).background(tint).border(LauWellTheme.strokes.control, fg, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(count.toString(), style = LauWellTheme.typography.metricSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = fg))
    }
}

/** The × on a cell with cards: a small ink disc in a touch target that overlaps the ring's corner. */
@Composable
private fun RemoveBadge(onRemove: () -> Unit, modifier: Modifier) {
    val colors = LauWellTheme.colors
    Box(
        modifier
            .size(BadgeTarget)
            .clickable(role = Role.Button, onClickLabel = "Remove its cards", onClick = onRemove)
            .semantics { contentDescription = "Remove the cards" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(colors.accent), contentAlignment = Alignment.Center) {
            LauWellIcon(R.drawable.ic_close, contentDescription = null, tint = colors.onAccent, size = 10.dp)
        }
    }
}

/** The day pane's surface: the surface colour, a hairline on its left edge. */
@Composable
internal fun Modifier.dayPaneBackground(): Modifier {
    val colors = LauWellTheme.colors
    return background(colors.surface).drawBehind { drawLine(colors.panelLine, Offset(0f, 0f), Offset(0f, size.height), 1.dp.toPx()) }
}

/** The day pane's padding, around its content. */
internal val DayPanePadding = 18.dp

/**
 * The Tracker's day pane (design v03 18b), for the selected day of [board]: when it was ("TODAY",
 * "2 DAYS AGO"), its date, then a panel of [metrics] with that day's value. With [recordedOnly]
 * (add mode, board N) the panel keeps the recorded ones and a line counts the rest; otherwise
 * every metric shows, "Not logged" without a value. A row opens the detail with [onOpenMetric].
 */
@Composable
internal fun DaySummary(
    metrics: List<MetricDefinition>,
    board: WeekBoard,
    selected: Int,
    onOpenMetric: ((MetricId) -> Unit)? = null,
    recordedOnly: Boolean = false,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val spacing = LauWellTheme.spacing
    val date = weekDates(board.end)[selected]
    val values = metrics.map { metric -> metric to board.rows[metric.id]?.days?.getOrNull(selected) }
    val shown = if (recordedOnly) values.filter { it.second != null } else values
    Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                text = ago(date, LocalDate.now()).uppercase(),
                style = type.label.copy(color = colors.ink2),
            )
            BasicText(
                text = date.format(DayTitle),
                style = type.greeting.copy(color = colors.ink),
                modifier = Modifier.semantics { heading() },
            )
        }
        if (shown.isNotEmpty()) {
            Panel(contentPadding = PaddingValues(horizontal = spacing.sm)) {
                shown.forEachIndexed { index, (metric, value) ->
                    if (index > 0) PanelDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp)
                            .then(if (onOpenMetric != null) Modifier.clickable(role = Role.Button) { onOpenMetric(metric.id) } else Modifier),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LauWellIcon(metric.icon, contentDescription = null, tint = colors.forCategory(metric.category).fg, size = 17.dp)
                        BasicText(
                            text = metric.label,
                            style = type.control.copy(color = colors.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        BasicText(
                            text = value ?: "Not logged",
                            style = if (value != null) type.metricSmall.copy(color = colors.ink) else type.caption.copy(color = colors.ink2),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        if (recordedOnly) {
            val missing = values.size - shown.size
            val text = when {
                shown.isEmpty() -> "Nothing logged on this day · tap + in the table"
                missing > 0 -> "$missing more not logged · tap + in the table"
                else -> null
            }
            text?.let { BasicText(it, style = type.caption.copy(color = colors.ink2)) }
        }
    }
}

/** The [MiniChartDays] dates of the week ending [end], oldest first. */
internal fun weekDates(end: LocalDate): List<LocalDate> = (MiniChartDays - 1 downTo 0).map { end.minusDays(it.toLong()) }

/** "10 – 16 Oct", or "28 Sep – 4 Oct" across two months. */
internal fun weekLabel(end: LocalDate): String {
    val start = end.minusDays(MiniChartDays - 1L)
    return if (start.month == end.month) "${start.dayOfMonth} – ${end.format(DayMonth)}"
    else "${start.format(DayMonth)} – ${end.format(DayMonth)}"
}

private val MetricColumnWidth = 152.dp
private val AddedRing = 26.dp
private val BadgeTarget = 22.dp
private val BadgeShift = 10.dp
private const val SlideMillis = 320
/**
 * The board's column on a window [width] wide, in both modes (charts, add mode): the design's 404 dp
 * (board N), half the width on a wider screen. The day pane, and add mode's cards, take the rest.
 */
internal fun boardWidth(width: Dp): Dp = maxOf(BoardWidth, width / 2)

private val BoardWidth = 404.dp
// English names: the screens around them are English (as in DayList).
private val DayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val DayTitle = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.ENGLISH)
private val DayLetter = DateTimeFormatter.ofPattern("EEEEE", Locale.ENGLISH)
private val CellDay = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.ENGLISH)
