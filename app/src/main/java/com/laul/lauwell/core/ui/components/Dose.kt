package com.laul.lauwell.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.common.clockTime
import com.laul.lauwell.core.common.dayClockTime
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.medication.DoseState
import com.laul.lauwell.core.medication.DoseWindow
import com.laul.lauwell.core.medication.isInDoseWindow
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.Duration
import java.time.LocalDateTime

// The medication building blocks of the locked folded-phone design (decision "Medication screens", 2026-12-05;
// `docs/designs/final-medications-folded.html`): the split check | arrow button and its menu (Today), the dose
// outcome on a Today row, the dose dot and the day-timeline row (History). Times are 12h, as on every screen. The
// on-time rule (DoseState, DoseWindow) is the domain's: core.medication.Doses.

/** What the user picked to record a dose: the check, or a line of the arrow's menu. */
sealed interface DoseChoice {
    /** Taken at the scheduled time (the check inside the window, or the menu's first line). */
    data object AsScheduled : DoseChoice

    /** Taken now: [at] is the time the menu showed, kept as the take's time. */
    data class Now(val at: LocalDateTime) : DoseChoice

    /** Taken at a time the user will pick: the caller opens the time picker. */
    data object AnotherTime : DoseChoice

    /** Not taken, on purpose. No reason asked for now. */
    data object Skip : DoseChoice
}

/**
 * The split button at the end of a dose row on Today: a check, then an arrow, in one 40dp pill outlined in the
 * Treatments color. The check records the dose at its scheduled time when [now] is inside the ±1 h window, and
 * opens the menu otherwise; the arrow always opens the menu. The menu rises above the button, aligned on its end.
 *
 * @param now read when the button is tapped, so the menu's "Now" line shows the current time.
 */
@Composable
fun RecordDoseButton(
    medicationName: String,
    scheduled: LocalDateTime,
    onChoice: (DoseChoice) -> Unit,
    modifier: Modifier = Modifier,
    now: () -> LocalDateTime = LocalDateTime::now,
) {
    val colors = LauWellTheme.colors
    val fg = colors.forCategory(Category.Treatments).fg
    var menuAt by remember { mutableStateOf<LocalDateTime?>(null) }
    val shape = RoundedCornerShape(percent = 50)
    Box(modifier) {
        Row(
            Modifier
                .height(40.dp)
                .clip(shape)
                .border(LauWellTheme.strokes.control, fg, shape)
                .background(colors.surface),
        ) {
            SplitPart(
                icon = R.drawable.ic_check,
                contentDescription = "Record $medicationName",
                tint = fg,
                width = 42.dp,
                iconSize = 22.dp,
                onClick = {
                    val at = now()
                    if (isInDoseWindow(scheduled, at)) onChoice(DoseChoice.AsScheduled) else menuAt = at
                },
            )
            Box(
                Modifier
                    .padding(vertical = LauWellTheme.spacing.xs)
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(fg.copy(alpha = 0.35f)),
            )
            SplitPart(
                icon = R.drawable.ic_expand_more,
                contentDescription = "More options for $medicationName",
                tint = fg,
                width = 30.dp,
                iconSize = 20.dp,
                onClick = { menuAt = now() },
            )
        }
        menuAt?.let { at -> DoseMenuPopup(scheduled, at, onDismiss = { menuAt = null }, onChoice = onChoice) }
    }
}

/** [DoseMenu] in a popup above its anchor ([AboveEnd]); closes itself once a line is picked. */
@Composable
private fun DoseMenuPopup(scheduled: LocalDateTime, at: LocalDateTime, onDismiss: () -> Unit, onChoice: (DoseChoice) -> Unit) {
    val gap = with(LocalDensity.current) { LauWellTheme.spacing.xs.roundToPx() }
    Popup(
        popupPositionProvider = remember(gap) { AboveEnd(gap) },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        DoseMenu(scheduled = scheduled, now = at, onChoice = { choice ->
            onDismiss()
            onChoice(choice)
        })
    }
}

@Composable
private fun SplitPart(
    @DrawableRes icon: Int,
    contentDescription: String,
    tint: Color,
    width: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .width(width)
            .fillMaxHeight()
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LauWellIcon(icon, contentDescription, tint, size = iconSize)
    }
}

/**
 * The record menu (design board 2), the same on Today and in History (decision "Recording a dose", 2026-12-19): at
 * the scheduled time, now with its weekday (amber outside the window: its time is kept), another time (a date and
 * a time, [DoseTimeSheet]), skip. 262dp wide, lifted on a shadow.
 */
@Composable
internal fun DoseMenu(scheduled: LocalDateTime, now: LocalDateTime, onChoice: (DoseChoice) -> Unit, modifier: Modifier = Modifier) {
    val colors = LauWellTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val off = !isInDoseWindow(scheduled, now)
    Column(
        modifier
            .width(262.dp)
            .shadow(12.dp, shape)
            .clip(shape)
            .background(colors.surface)
            .border(LauWellTheme.strokes.hairline, colors.lineSoft, shape),
    ) {
        DoseMenuLine(R.drawable.ic_check, colors.dose.onTime, "At ${clockTime(scheduled)}, as scheduled", colors.ink, "On time") {
            onChoice(DoseChoice.AsScheduled)
        }
        MenuDivider()
        val nowSub = when {
            !off -> "The time is kept"
            now.isAfter(scheduled) -> "Late: the time is kept"
            else -> "Early: the time is kept"
        }
        val nowColor = if (off) colors.dose.late else colors.ink
        DoseMenuLine(R.drawable.ic_schedule, nowColor, "Now · ${dayClockTime(now)}", nowColor, nowSub) {
            onChoice(DoseChoice.Now(now))
        }
        MenuDivider()
        DoseMenuLine(R.drawable.ic_edit, colors.ink, "Another time…", colors.ink) { onChoice(DoseChoice.AnotherTime) }
        MenuDivider()
        DoseMenuLine(R.drawable.ic_close, colors.ink2, "Skip", colors.ink2) { onChoice(DoseChoice.Skip) }
    }
}

@Composable
private fun DoseMenuLine(
    @DrawableRes icon: Int,
    iconTint: Color,
    title: String,
    titleColor: Color,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val type = LauWellTheme.typography
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm),
    ) {
        LauWellIcon(icon, contentDescription = null, tint = iconTint, size = 20.dp)
        Column(Modifier.weight(1f)) {
            BasicText(title, style = type.item.copy(color = titleColor, fontWeight = FontWeight.SemiBold))
            if (subtitle != null) BasicText(subtitle, style = type.caption.copy(color = LauWellTheme.colors.ink2))
        }
    }
}

@Composable
private fun MenuDivider() {
    Box(Modifier.fillMaxWidth().height(LauWellTheme.strokes.hairline).background(LauWellTheme.colors.lineSoft))
}

/** Puts a popup above its anchor, end-aligned, [gap] px apart; below it when there is no room above. */
private class AboveEnd(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val above = anchorBounds.top - gap - popupContentSize.height
        val y = if (above >= 0) above else anchorBounds.bottom + gap
        return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)), y)
    }
}

/**
 * What replaces the [RecordDoseButton] once a dose is recorded (design board 4): a teal disc with a check when
 * on time, a clock and the time taken in amber when late, a cross and "Skipped" in grey. Nothing when not taken.
 */
@Composable
fun DoseOutcomeBadge(state: DoseState, takenAt: String?, modifier: Modifier = Modifier) {
    val colors = LauWellTheme.colors
    when (state) {
        DoseState.OnTime -> Box(modifier.padding(end = LauWellTheme.spacing.xs)) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(colors.dose.onTime),
                contentAlignment = Alignment.Center,
            ) {
                LauWellIcon(R.drawable.ic_check, contentDescription = "Taken on time", tint = colors.dose.onFilled, size = 18.dp)
            }
        }
        DoseState.Late, DoseState.Skipped -> OutcomeLabel(state, takenAt, modifier.height(44.dp).padding(horizontal = LauWellTheme.spacing.xs))
        DoseState.NotTaken -> Unit
    }
}

/**
 * A recorded dose on a Today row: its [DoseOutcomeBadge], which opens the record menu again when tapped, to change
 * it (a late time, a skip that was a take); the new choice replaces the recording.
 */
@Composable
fun RecordedDose(
    medicationName: String,
    scheduled: LocalDateTime,
    state: DoseState,
    takenAt: String?,
    onChoice: (DoseChoice) -> Unit,
    modifier: Modifier = Modifier,
    now: () -> LocalDateTime = LocalDateTime::now,
) {
    var menuAt by remember { mutableStateOf<LocalDateTime?>(null) }
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(percent = 50))
            .clickable(onClickLabel = "Change $medicationName's recording", role = Role.Button) { menuAt = now() },
        contentAlignment = Alignment.Center,
    ) {
        DoseOutcomeBadge(state, takenAt)
        menuAt?.let { at -> DoseMenuPopup(scheduled, at, onDismiss = { menuAt = null }, onChoice = onChoice) }
    }
}

/**
 * The time a late take shows ([DoseOutcomeBadge], [DoseTimelineRow]): "9:20 AM", or "Fri 10:15 AM" when taken on
 * another day than scheduled. Null for a skip.
 */
fun DoseTaken.takenText(): String? {
    val at = at ?: return null
    return if (scheduledFor == null || at.toLocalDate() == scheduledFor.toLocalDate()) clockTime(at) else dayClockTime(at)
}

/**
 * A clock + time (late), a cross + "Skipped", or a check + "On time" (or "As needed", for a take with no schedule):
 * the outcome as words, Today and History.
 */
@Composable
private fun OutcomeLabel(state: DoseState, takenAt: String?, modifier: Modifier = Modifier, asNeeded: Boolean = false) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val label = type.control.copy(lineHeight = 18.sp)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        when (state) {
            DoseState.OnTime -> {
                LauWellIcon(R.drawable.ic_check, contentDescription = null, tint = colors.dose.onTime, size = 16.dp)
                BasicText(if (asNeeded) "As needed" else "On time", style = label.copy(color = colors.dose.onTimeText))
            }
            DoseState.Late -> {
                LauWellIcon(R.drawable.ic_schedule, contentDescription = "Taken late at", tint = colors.dose.late, size = 16.dp)
                BasicText(takenAt ?: "Late", style = type.metricSmall.copy(fontSize = 13.sp, color = colors.dose.late))
            }
            DoseState.Skipped -> {
                LauWellIcon(R.drawable.ic_close, contentDescription = null, tint = colors.ink2, size = 16.dp)
                BasicText("Skipped", style = label.copy(color = colors.ink2))
            }
            DoseState.NotTaken -> Unit
        }
    }
}

/**
 * A dose's dot on the History rail: filled teal (on time) or amber (late), outlined red (skipped) or grey
 * (not taken yet). The outlined ones are filled with the page background so the rail does not run through them.
 */
@Composable
fun DoseDot(state: DoseState, modifier: Modifier = Modifier, size: Dp = 12.dp) {
    val colors = LauWellTheme.colors
    val (ring, filled) = when (state) {
        DoseState.OnTime -> colors.dose.onTime to true
        DoseState.Late -> colors.dose.late to true
        DoseState.Skipped -> colors.dose.skipped to false
        DoseState.NotTaken -> colors.dose.pending to false
    }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (filled) ring else colors.bg)
            .border(2.dp, ring, CircleShape),
    )
}

/** Where a row sits on the day's rail: the rail starts at the first dot and stops at the last. */
enum class RailPosition { First, Middle, Last, Only }

/**
 * One dose on the History day timeline (design board 8, the v2-B2 timeline): the scheduled time, the rail with
 * its [DoseDot], and a card with the name, the strength and the outcome on the right ("Log it" while not taken).
 * Names of recorded doses are drawn in `ink2`, the pending one in ink. An as-needed take ([asNeeded]) sits at the time
 * it was taken, teal, "As needed".
 *
 * @param scheduled the scheduled dose ("Log it" opens the record menu for it); its time heads the row.
 * @param onChoice a line of the menu "Log it" opens; null hides "Log it" (a dose not due yet).
 * @param now read when "Log it" is tapped, for the menu's "Now" line.
 */
@Composable
fun DoseTimelineRow(
    scheduled: LocalDateTime,
    name: String,
    strength: String,
    state: DoseState,
    takenAt: String?,
    position: RailPosition,
    modifier: Modifier = Modifier,
    asNeeded: Boolean = false,
    onChoice: ((DoseChoice) -> Unit)? = null,
    now: () -> LocalDateTime = LocalDateTime::now,
) {
    var menuAt by remember { mutableStateOf<LocalDateTime?>(null) }
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText(
            clockTime(scheduled),
            style = type.metricSmall.copy(fontSize = 13.sp, lineHeight = 20.sp, color = colors.ink2),
            maxLines = 1,
            modifier = Modifier.width(TimelineTimeWidth).padding(top = 16.dp),
        )
        Box(
            Modifier
                .width(14.dp)
                .fillMaxHeight()
                .drawBehind {
                    val x = 7.dp.toPx()
                    val top = if (position == RailPosition.First || position == RailPosition.Only) 18.dp.toPx() else 0f
                    val bottom = if (position == RailPosition.Last || position == RailPosition.Only) 30.dp.toPx() else size.height
                    if (bottom > top) drawLine(colors.lineSoft, Offset(x, top), Offset(x, bottom), strokeWidth = 2.dp.toPx())
                },
        ) {
            DoseDot(state, Modifier.offset(x = 1.dp, y = 18.dp))
        }
        Row(
            Modifier
                .weight(1f)
                .padding(start = 6.dp, top = 4.dp, bottom = 4.dp)
                .clip(LauWellTheme.shapes.panel)
                .background(colors.panel)
                .border(LauWellTheme.strokes.hairline, colors.panelLine, LauWellTheme.shapes.panel)
                .heightIn(min = 56.dp)
                .padding(horizontal = LauWellTheme.spacing.sm, vertical = 10.dp)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs),
        ) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
                BasicText(
                    name,
                    style = type.item.copy(fontSize = 16.sp, lineHeight = 22.sp, color = if (state == DoseState.NotTaken) colors.ink else colors.ink2),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                )
                BasicText(
                    strength,
                    style = type.metricSmall.copy(fontSize = 13.sp, color = colors.ink2),
                    maxLines = 1,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            if (state == DoseState.NotTaken) {
                if (onChoice != null) {
                    Box(
                        Modifier
                            .height(44.dp)
                            .clickable(onClickLabel = "Log $name", role = Role.Button) { menuAt = now() }
                            .padding(horizontal = LauWellTheme.spacing.xxs),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            "Log it",
                            style = type.control.copy(fontWeight = FontWeight.Bold, color = colors.ink, textDecoration = TextDecoration.Underline),
                        )
                        menuAt?.let { at -> DoseMenuPopup(scheduled, at, onDismiss = { menuAt = null }, onChoice = onChoice) }
                    }
                }
            } else {
                OutcomeLabel(state, takenAt, asNeeded = asNeeded)
            }
        }
    }
}

/** Wide enough for "12:00 PM" in 13sp Mono: the design's 44dp column held a 24h "20:00". */
private val TimelineTimeWidth = 64.dp
