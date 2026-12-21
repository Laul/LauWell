package com.laul.lauwell.core.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.common.clockTime
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * When a record was taken (design boards H and I, Notion → Decisions Tracker: *Date + time row on every
 * record*): one 44dp row under a card's data fields. Left two thirds: a strip of days showing exactly
 * four at a time, scrolled a whole day at a time, ending on [today]; right third: the time, optional.
 *
 * The time tile is empty on open ("Add time", dashed). Tapping it lifts the drums (hour, and minutes in
 * 5-minute steps) over the row: on [today] they open on the time now, on another day blank, so a past
 * record gets no time unless one is picked; tapping the drums' middle band, or a day, puts them away.
 * A set time shows in a tinted tile; its ✕ badge or a long-press clears it. A day without a time is
 * saved untimed (*Recording time is optional*): that rule belongs to the caller, this row only reports
 * [time] null.
 *
 * @param day the chosen day; kept in the strip even when older than [firstDay].
 * @param firstDay the oldest day the strip offers.
 * @param openDrums start with the drums up (previews).
 * @param suggestedTime the time the drums open on, on [today], when no time is set yet.
 */
@Composable
fun DateTimeRow(
    day: LocalDate,
    onDayChange: (LocalDate) -> Unit,
    time: LocalTime?,
    onTimeChange: (LocalTime?) -> Unit,
    category: Category,
    today: LocalDate,
    modifier: Modifier = Modifier,
    firstDay: LocalDate = today.minusDays(StripDaysBack),
    suggestedTime: () -> LocalTime = { LocalTime.now() },
    openDrums: Boolean = false,
) {
    var editing by rememberSaveable { mutableStateOf(openDrums) }
    val drumsOpen = editing
    Row(modifier.fillMaxWidth().height(RowHeight), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DayStrip(
            day = day,
            onDayChange = {
                editing = false
                onDayChange(it)
            },
            category = category,
            today = today,
            firstDay = firstDay,
            modifier = Modifier.weight(2f),
        )
        TimeTile(
            time = time,
            drumsOpen = drumsOpen,
            category = category,
            onOpen = {
                // Today opens on the time now; another day opens blank, so no time is put on it by default.
                if (time == null && day == today) onTimeChange(drumTime(suggestedTime()))
                editing = true
            },
            onClose = { editing = false },
            onChange = onTimeChange,
            onClear = {
                editing = false
                onTimeChange(null)
            },
            modifier = Modifier.weight(1f),
        )
    }
}

/** Days back from today the strip offers by default. */
const val StripDaysBack = 90L

/** The strip's days, oldest first: [firstDay] (or [selected], if older) to [today]. */
internal fun stripDays(firstDay: LocalDate, today: LocalDate, selected: LocalDate): List<LocalDate> {
    val start = minOf(firstDay, selected, today)
    return (0..ChronoUnit.DAYS.between(start, today)).map { start.plusDays(it) }
}

/** The first day shown so that [selected] is in view, as far right as it can be (today rightmost). */
internal fun stripStart(days: List<LocalDate>, selected: LocalDate, visible: Int = VisibleDays): Int =
    (days.indexOf(selected) - (visible - 1)).coerceAtLeast(0)

/** "Today", or the weekday's short name ("Tue"). */
internal fun stripDayName(day: LocalDate, today: LocalDate): String =
    if (day == today) "Today" else day.format(WeekdayFormat)

/** [time] on the drums: minutes down to a 5-minute step, no seconds. */
internal fun drumTime(time: LocalTime): LocalTime =
    LocalTime.of(time.hour, time.minute / MinuteStep * MinuteStep)

/**
 * [time] [steps] hours later (earlier when negative) on a 12-hour drum: 11, 12, 1… within its half of
 * the day, which only the AM / PM drum changes; the minutes stay.
 */
internal fun stepHour(time: LocalTime, steps: Int): LocalTime =
    time.withHour(time.hour / 12 * 12 + Math.floorMod(time.hour % 12 + steps, 12))

/** [time] in the afternoon half of the day ([pm]) or the morning one, same clock reading. */
internal fun withMeridiem(time: LocalTime, pm: Boolean): LocalTime = when {
    pm && time.hour < 12 -> time.plusHours(12)
    !pm && time.hour >= 12 -> time.minusHours(12)
    else -> time
}

/** The hour as the 12-hour drum shows it: "12", "1" … "11". */
internal fun hourText(time: LocalTime): String = (if (time.hour % 12 == 0) 12 else time.hour % 12).toString()

/** "AM" or "PM". */
internal fun meridiemText(time: LocalTime): String = if (time.hour < 12) "AM" else "PM"

/** [time] [steps] 5-minute steps later (earlier when negative), within its hour, as a drum turns; the hour stays. */
internal fun stepMinute(time: LocalTime, steps: Int): LocalTime =
    time.withMinute(Math.floorMod(time.minute / MinuteStep + steps, 60 / MinuteStep) * MinuteStep)

/** "7:40 AM". */
internal fun timeText(time: LocalTime): String = clockTime(time)

/**
 * The strip of days alone, [visibleDays] in view (four by default; a week in the dose time sheet), ending on [today]
 * (also a course's last day in the end sheet, or its first day in the add flow). Older days scroll in from the left.
 */
@Composable
internal fun DayStrip(
    day: LocalDate,
    onDayChange: (LocalDate) -> Unit,
    category: Category,
    today: LocalDate,
    firstDay: LocalDate,
    modifier: Modifier = Modifier,
    visibleDays: Int = VisibleDays,
) {
    val gap = if (visibleDays > VisibleDays) 4.dp else 6.dp
    val days = remember(firstDay, today, day) { stripDays(firstDay, today, day) }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = stripStart(days, day, visibleDays))
    // A day chosen elsewhere (the week table) scrolls into view.
    LaunchedEffect(day, days) {
        val index = days.indexOf(day)
        val first = state.firstVisibleItemIndex
        val inView = index in first until first + visibleDays && !(index == first && state.firstVisibleItemScrollOffset > 0)
        if (!inView) state.animateScrollToItem(stripStart(days, day, visibleDays))
    }
    BoxWithConstraints(modifier.height(RowHeight)) {
        // Exactly [visibleDays] days, no peek: the strip snaps a whole day at a time.
        // Whole pixels, so the last day's border isn't cut by rounding.
        val dayWidth = with(LocalDensity.current) { ((constraints.maxWidth - gap.roundToPx() * (visibleDays - 1)) / visibleDays).toDp() }
        LazyRow(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(days, key = { _, it -> it.toEpochDay() }) { _, it ->
                DayButton(it, selected = it == day, today, category, Modifier.width(dayWidth)) { onDayChange(it) }
            }
        }
    }
}

/** One day: weekday (or "Today") over the date in Mono; the chosen one in the category `fg` on its `tint`. */
@Composable
private fun DayButton(day: LocalDate, selected: Boolean, today: LocalDate, category: Category, modifier: Modifier, onClick: () -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val categoryColor = colors.forCategory(category)
    val shape = LauWellTheme.shapes.chip
    Column(
        modifier = modifier
            .height(RowHeight)
            .clip(shape)
            .background(if (selected) categoryColor.tint else colors.surface)
            .border(LauWellTheme.strokes.control, if (selected) categoryColor.fg else colors.lineSoft, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = day.format(DayDescription).let { if (day == today) "Today, $it" else it } },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText(
            stripDayName(day, today),
            style = type.control.copy(fontSize = 10.5.sp, lineHeight = 13.sp, color = if (selected) categoryColor.fg else colors.ink2),
            maxLines = 1,
        )
        BasicText(
            day.dayOfMonth.toString(),
            style = type.metricSmall.copy(fontSize = 16.sp, lineHeight = 20.sp, color = if (selected) categoryColor.fg else colors.ink),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimeTile(
    time: LocalTime?,
    drumsOpen: Boolean,
    category: Category,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onChange: (LocalTime) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val categoryColor = colors.forCategory(category)
    val shape = LauWellTheme.shapes.control
    val stroke = LauWellTheme.strokes.control
    val haptics = LocalHapticFeedback.current
    Box(modifier.height(RowHeight)) {
        when {
            drumsOpen -> Drums(time, onChange, onClose, category)
            time == null -> Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(colors.surface)
                    .drawBehind {
                        val width = stroke.toPx()
                        drawRoundRect(
                            color = colors.ink2,
                            topLeft = Offset(width / 2, width / 2),
                            size = Size(size.width - width, size.height - width),
                            cornerRadius = CornerRadius(8.dp.toPx()),
                            style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                        )
                    }
                    .clickable(onClickLabel = "Add a time", role = Role.Button, onClick = onOpen)
                    .semantics { contentDescription = "Time, optional, not set" },
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LauWellIcon(R.drawable.ic_schedule, contentDescription = null, tint = colors.ink2, size = 18.dp)
                BasicText("Add time", style = type.control.copy(color = colors.ink2), maxLines = 1)
            }
            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(categoryColor.tint)
                    .border(stroke, categoryColor.fg, shape)
                    .combinedClickable(
                        onClickLabel = "Change the time",
                        onLongClickLabel = "Clear the time",
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClear()
                        },
                        onClick = onOpen,
                    )
                    .semantics { contentDescription = "Time ${timeText(time)}" }
                    .padding(end = 22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row {
                    BasicText(
                        "${hourText(time)}:${twoDigits(time.minute)}",
                        style = type.metric.copy(fontSize = 18.sp, color = categoryColor.fg),
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline(),
                    )
                    BasicText(
                        " ${meridiemText(time)}",
                        style = type.control.copy(fontSize = 12.sp, color = categoryColor.fg),
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
        }
        if (time != null) {
            // The disc sits 4dp inside the set tile's top-right corner; on the drums, centred on their top-right
            // corner (14dp above the row), so it hides none of the AM / PM drum.
            ClearBadge(onClear, Modifier.align(Alignment.TopEnd).offset(x = if (drumsOpen) 18.dp else 4.dp, y = if (drumsOpen) (-32).dp else (-4).dp))
        }
    }
}

/**
 * The hour (12-hour), minute and AM / PM drums ([drums]: Compact, 72dp tall, over the row and 14dp beyond it above and below; Large, 168dp, in a sheet): drag a drum up or down, or tap
 * the value above or below the band, a haptic tick per step. Tapping the band puts the drums away.
 */
@Composable
internal fun Drums(
    time: LocalTime?,
    onChange: (LocalTime) -> Unit,
    onClose: () -> Unit,
    category: Category,
    drums: DrumsSize = DrumsSize.Compact,
) {
    val colors = LauWellTheme.colors
    val categoryColor = colors.forCategory(category)
    val shape = LauWellTheme.shapes.drums
    Box(
        Modifier
            .zIndex(1f)
            .fillMaxWidth()
            // Compact: taller than the row, centred on it, 14dp over and under. Large: a sheet's own wheel.
            .requiredHeight(drums.item * 3)
            .shadow(8.dp, shape)
            .clip(shape)
            .background(colors.surface)
            .border(2.dp, categoryColor.fg, shape),
    ) {
        Box(
            Modifier
                .padding(horizontal = 4.dp)
                .offset(y = drums.item)
                .fillMaxWidth()
                .height(drums.item)
                .clip(LauWellTheme.shapes.drumBand)
                .background(categoryColor.tint),
        )
        Row(
            Modifier.fillMaxSize().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Blank (another day, no time yet): the first turn of any drum shows 12:00 PM, then it moves.
            fun blank(offset: Int) = if (offset == 0) "––" else null
            Drum("Hour", drums.digits, { offset -> time?.let { hourText(stepHour(it, offset)) } ?: blank(offset) }, { by ->
                onChange(if (time == null) BlankStart else stepHour(time, by))
            }, onClose, category, drums)
            val colon = if (drums.large) LauWellTheme.typography.metricLarge else LauWellTheme.typography.metric.copy(fontSize = 18.sp)
            BasicText(":", style = colon.copy(color = categoryColor.fg))
            Drum("Minutes", drums.digits, { offset -> time?.let { twoDigits(stepMinute(it, offset).minute) } ?: blank(offset) }, { by ->
                onChange(if (time == null) BlankStart else stepMinute(time, by))
            }, onClose, category, drums)
            // AM over PM, no wrap: the band holds one, the other shows below (AM) or above (PM).
            Drum("AM or PM", drums.meridiem, { offset ->
                time?.let {
                    val pm = it.hour >= 12
                    when (offset) {
                        0 -> meridiemText(it)
                        -1 -> if (pm) "AM" else null
                        else -> if (pm) null else "PM"
                    }
                } ?: blank(offset)
            }, { by -> onChange(if (time == null) BlankStart else withMeridiem(time, pm = by > 0)) }, onClose, category, drums, small = true)
        }
    }
}

/**
 * One drum, [width] wide: [label] (0 = the band, -1 above, 1 below; null for nothing) with the
 * neighbours faded. [step] turns it by a number of steps, positive = later; [small] for AM / PM.
 */
@Composable
private fun Drum(
    name: String,
    width: Dp,
    label: (Int) -> String?,
    step: (Int) -> Unit,
    onClose: () -> Unit,
    category: Category,
    drums: DrumsSize,
    small: Boolean = false,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val categoryColor = colors.forCategory(category)
    val haptics = LocalHapticFeedback.current
    val onStep by rememberUpdatedState<(Int) -> Unit> { by ->
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        step(by)
    }
    val close by rememberUpdatedState(onClose)
    val current = label(0)
    Column(
        Modifier
            .width(width)
            .fillMaxHeight()
            .semantics {
                contentDescription = name
                stateDescription = current?.takeUnless { it == "––" } ?: "Not set"
            }
            .pointerInput(drums) {
                val itemPx = drums.item.toPx()
                var dragged = 0f
                detectVerticalDragGestures(onDragStart = { dragged = 0f }) { change, dy ->
                    change.consume()
                    dragged += dy
                    // Dragging up brings the next value into the band.
                    val steps = (-dragged / itemPx).toInt()
                    if (steps != 0) {
                        dragged += steps * itemPx
                        onStep(steps)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val third = size.height / 3f
                    when {
                        offset.y < third -> onStep(-1)
                        offset.y > 2 * third -> onStep(1)
                        else -> close()
                    }
                }
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        listOf(-1, 0, 1).forEach { offset ->
            Box(Modifier.height(drums.item).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val shown = label(offset) ?: return@Box
                if (offset == 0) {
                    val style = when {
                        drums.large && small -> type.metric
                        drums.large -> type.metricLarge
                        small -> type.control
                        else -> type.metric
                    }
                    BasicText(shown, style = style.copy(color = categoryColor.fg), maxLines = 1)
                } else {
                    val style = when {
                        drums.large && small -> type.control.copy(fontSize = 15.sp)
                        drums.large -> type.metric
                        small -> type.control.copy(fontSize = 11.sp)
                        else -> type.metricSmall
                    }.copy(color = colors.ink)
                    BasicText(shown, style = style, modifier = Modifier.alpha(0.4f), maxLines = 1)
                }
            }
        }
    }
}

/**
 * How big the drums are: [Compact] over a 44dp form row (72dp, three 24dp lines); [Large] in a sheet
 * of its own, where a finger needs room to pick a value (168dp, three 56dp lines).
 */
internal enum class DrumsSize(val item: Dp, val digits: Dp, val meridiem: Dp, val large: Boolean) {
    Compact(item = 24.dp, digits = 28.dp, meridiem = 26.dp, large = false),
    Large(item = 56.dp, digits = 72.dp, meridiem = 64.dp, large = true),
}

private fun twoDigits(n: Int) = "%02d".format(Locale.ROOT, n)

/** The ✕ that clears a set time: a 20dp ink disc, centred in a 36dp touch target. */
@Composable
private fun ClearBadge(onClear: () -> Unit, modifier: Modifier) {
    val colors = LauWellTheme.colors
    Box(
        modifier
            .zIndex(2f)
            .size(BadgeTarget)
            .clickable(onClickLabel = "Clear the time", role = Role.Button, onClick = onClear)
            .semantics { contentDescription = "Clear time" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(colors.accent), contentAlignment = Alignment.Center) {
            LauWellIcon(R.drawable.ic_close, contentDescription = null, tint = colors.onAccent, size = 13.dp)
        }
    }
}

private const val VisibleDays = 4
private const val MinuteStep = 5
private val RowHeight = 44.dp
private val BlankStart = LocalTime.NOON
private val BadgeTarget = 36.dp
private val WeekdayFormat = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val DayDescription = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
