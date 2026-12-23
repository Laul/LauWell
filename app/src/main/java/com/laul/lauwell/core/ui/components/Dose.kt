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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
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
import com.laul.lauwell.core.common.clockTime
import com.laul.lauwell.core.common.dayClockTime
import com.laul.lauwell.core.medication.DoseState
import com.laul.lauwell.core.medication.DoseTaken
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.LocalDateTime

// The medication building blocks (decision "Medication screens", 2026-12-05; decision "Recording a dose", 2026-12-19,
// updated 2026-12-20 by docs/designs/medication-history-v1.html): the dose control and its three-dots menu, the same on
// Today and in History; the outcome words, the dose dot and the day-timeline row (History). Times are 12h, as on every
// screen. The on-time rule (DoseState, DoseWindow) is the domain's: core.medication.Doses.

/** What the user picked to record a dose: a button of the [DoseControl], or a line of its menu. */
sealed interface DoseChoice {
    /** Taken at the scheduled time (the check). */
    data object AsScheduled : DoseChoice

    /** Taken now (the clock): [at] is the time it was tapped, kept as the take's time. */
    data class Now(val at: LocalDateTime) : DoseChoice

    /** Taken at a time the user will pick: the caller opens [DoseTimeSheet]. */
    data object AnotherTime : DoseChoice

    /** Not taken, on purpose. No reason asked for now. */
    data object Skip : DoseChoice

    /** Back to not recorded: the recording is deleted (only offered on a recorded dose). */
    data object Reset : DoseChoice
}

/**
 * The end of a dose row, Today and History alike. Not recorded ([DoseState.NotTaken]): check (taken as scheduled),
 * clock (taken now) and three dots. Recorded: its outcome ([OutcomeLabel]) and the three dots. The dots open
 * [DoseRowMenu]: Another time…, Skip, and Reset on a recorded dose.
 *
 * @param showNow false swaps the clock for the history icon, which opens the day and time sheet
 *   ([DoseChoice.AnotherTime]): a dose of a past day, where one tap on "now" would record a take days late without
 *   the date in view (Lauranne, 2026-12-21). Same 44dp square, so the row keeps its layout.
 * @param now read when the clock is tapped: the take's time.
 */
@Composable
fun DoseControl(
    name: String,
    state: DoseState,
    takenAt: String?,
    onChoice: (DoseChoice) -> Unit,
    modifier: Modifier = Modifier,
    showNow: Boolean = true,
    now: () -> LocalDateTime = LocalDateTime::now,
) {
    val colors = LauWellTheme.colors
    val recorded = state != DoseState.NotTaken
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (recorded) {
            OutcomeLabel(state, takenAt, Modifier.padding(end = 4.dp))
        } else {
            ControlButton(R.drawable.ic_check, "$name taken as scheduled", colors.dose.onTime) { onChoice(DoseChoice.AsScheduled) }
            if (showNow) {
                ControlButton(R.drawable.ic_schedule, "$name taken now", colors.ink) { onChoice(DoseChoice.Now(now())) }
            } else {
                ControlButton(R.drawable.ic_history, "$name taken at another time", colors.ink) { onChoice(DoseChoice.AnotherTime) }
            }
        }
        MoreButton(name, recorded, skipped = state == DoseState.Skipped, onChoice)
    }
}

/** A 44dp outlined square of the dose control: check or clock. */
@Composable
private fun ControlButton(@DrawableRes icon: Int, contentDescription: String, tint: Color, onClick: () -> Unit) {
    val colors = LauWellTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(44.dp)
            .clip(shape)
            .background(colors.surface)
            .border(LauWellTheme.strokes.control, colors.lineSoft, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LauWellIcon(icon, contentDescription, tint, size = 20.dp)
    }
}

/** The three dots: a bare 44dp target opening [DoseRowMenu] above it, end-aligned ([AboveEnd]). */
@Composable
private fun MoreButton(name: String, recorded: Boolean, skipped: Boolean, onChoice: (DoseChoice) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val gap = with(LocalDensity.current) { LauWellTheme.spacing.xs.roundToPx() }
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button) { open = true },
        contentAlignment = Alignment.Center,
    ) {
        LauWellIcon(R.drawable.ic_more_horiz, "More options for $name", LauWellTheme.colors.ink, size = 20.dp)
        if (open) {
            Popup(
                popupPositionProvider = remember(gap) { AboveEnd(gap) },
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                DoseRowMenu(recorded, skipped, onChoice = { choice ->
                    open = false
                    onChoice(choice)
                })
            }
        }
    }
}

/**
 * The three-dots menu (design board "History, ⋯ menu", 2026-12-20): Another time… (the day and time sheet), Skip
 * (ticked when the dose is [skipped]), and, on a [recorded] dose, Reset (back to not recorded). 236dp wide.
 */
@Composable
internal fun DoseRowMenu(recorded: Boolean, skipped: Boolean, onChoice: (DoseChoice) -> Unit, modifier: Modifier = Modifier) {
    val colors = LauWellTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .width(236.dp)
            .shadow(12.dp, shape)
            .clip(shape)
            .background(colors.surface)
            .border(LauWellTheme.strokes.hairline, colors.lineSoft, shape),
    ) {
        DoseMenuLine(R.drawable.ic_edit, "Another time…", "Pick the day and time") { onChoice(DoseChoice.AnotherTime) }
        MenuDivider()
        DoseMenuLine(R.drawable.ic_close, "Skip", ticked = skipped) { onChoice(DoseChoice.Skip) }
        if (recorded) {
            MenuDivider()
            DoseMenuLine(R.drawable.ic_undo, "Reset", "Back to not recorded") { onChoice(DoseChoice.Reset) }
        }
    }
}

@Composable
private fun DoseMenuLine(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String? = null,
    ticked: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LauWellTheme.colors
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
        LauWellIcon(icon, contentDescription = null, tint = colors.ink, size = 20.dp)
        Column(Modifier.weight(1f)) {
            BasicText(title, style = type.item.copy(color = colors.ink, fontWeight = FontWeight.SemiBold))
            if (subtitle != null) BasicText(subtitle, style = type.caption.copy(color = colors.ink2))
        }
        if (ticked) LauWellIcon(R.drawable.ic_check, contentDescription = "Current", tint = colors.dose.onTime, size = 20.dp)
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
 * The time a late take shows ([OutcomeLabel]): "9:20 AM", or "Fri 10:15 AM" when taken on another day than
 * scheduled. Null for a skip.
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
 * its [DoseDot], and a card with the name, the strength and the [DoseControl] on the right. Names of recorded doses are
 * drawn in `ink2`, the pending one in ink. An as-needed take ([asNeeded]) sits at the time it was taken, teal,
 * "As needed", with no control.
 *
 * Today's Medications section uses the same row without the hour column ([showTime] off: the hour is in the
 * section heading).
 *
 * @param scheduled the scheduled dose; its time heads the row when [showTime].
 * @param onChoice what the control picked; null shows the outcome only (a dose not due yet, an as-needed take).
 * @param showNow the control's clock ([DoseControl]): off on a past day's dose.
 * @param detail a second line under the name, the name then in bold (Today: "1 tablet · 8:00 PM").
 * @param onOpen a tap on the name or the strength: opens the medication in Care; null leaves them plain text.
 * @param now read when the clock is tapped: the take's time.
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
    showNow: Boolean = true,
    showTime: Boolean = true,
    detail: AnnotatedString? = null,
    onOpen: (() -> Unit)? = null,
    now: () -> LocalDateTime = LocalDateTime::now,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showTime) {
            BasicText(
                clockTime(scheduled),
                style = type.metricSmall.copy(fontSize = 13.sp, lineHeight = 20.sp, color = colors.ink2),
                maxLines = 1,
                // Centred on the row, like the dot and the card's text line.
                modifier = Modifier.width(TimelineTimeWidth).align(Alignment.CenterVertically),
            )
        }
        Box(
            Modifier
                .width(14.dp)
                .fillMaxHeight()
                .drawBehind {
                    // The rail starts at the first dot's top and stops at the last dot's bottom.
                    val x = 7.dp.toPx()
                    val half = 6.dp.toPx()
                    val top = if (position == RailPosition.First || position == RailPosition.Only) size.height / 2 - half else 0f
                    val bottom = if (position == RailPosition.Last || position == RailPosition.Only) size.height / 2 + half else size.height
                    if (bottom > top) drawLine(colors.lineSoft, Offset(x, top), Offset(x, bottom), strokeWidth = 2.dp.toPx())
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            DoseDot(state, Modifier.offset(x = 1.dp))
        }
        Row(
            Modifier
                .weight(1f)
                .padding(start = 6.dp, top = 4.dp, bottom = 4.dp)
                .clip(LauWellTheme.shapes.panel)
                .background(colors.panel)
                .border(LauWellTheme.strokes.hairline, colors.panelLine, LauWellTheme.shapes.panel)
                .heightIn(min = 56.dp)
                // With a control, its 44dp targets reach 6dp from the card's end, top and bottom (as drawn).
                .padding(start = LauWellTheme.spacing.sm, end = if (onChoice != null) 6.dp else LauWellTheme.spacing.sm, top = 6.dp, bottom = 6.dp)
                .semantics(mergeDescendants = onChoice == null) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs),
        ) {
            // The tap target is the box; the text line inside it stays centred on the card (name and strength share a baseline).
            Box(
                Modifier
                    .weight(1f)
                    .then(
                        if (onOpen == null) Modifier
                        else Modifier
                            .heightIn(min = 44.dp)
                            .clickable(role = Role.Button, onClickLabel = "Open $name", onClick = onOpen),
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
                        BasicText(
                            name,
                            style = type.item.copy(
                                fontSize = 16.sp,
                                lineHeight = 22.sp,
                                // Bold with a second line, so the name leads the two.
                                fontWeight = if (detail != null) FontWeight.Bold else type.item.fontWeight,
                                color = if (state == DoseState.NotTaken) colors.ink else colors.ink2,
                            ),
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
                    detail?.let {
                        BasicText(it, style = type.body.copy(fontSize = 14.sp, lineHeight = 20.sp, color = colors.ink2), maxLines = 1)
                    }
                }
            }
            if (onChoice != null) {
                DoseControl(name, state, takenAt, onChoice, showNow = showNow, now = now)
            } else {
                OutcomeLabel(state, takenAt, asNeeded = asNeeded)
            }
        }
    }
}

/** Wide enough for "12:00 PM" in 13sp Mono: the design's 44dp column held a 24h "20:00". */
private val TimelineTimeWidth = 64.dp
