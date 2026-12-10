package com.laul.lauwell.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.laul.lauwell.R
import com.laul.lauwell.core.ui.theme.LauWellTheme

// Choosing and adding, as the medication screens draw them (docs/designs/final-medications-folded.html, boards 6 to 12):
// option chips, a dashed "add" row, a − / + stepper, tabs under a screen title, a field label, a label-value row and
// the outlined danger button. Shared, so the next Care screens (ostomy, appointments) reuse them.

/**
 * One choice among a few ("Today", "With food", "Dose changed"): 40dp tall, a 1.5dp `lineSoft` outline on
 * `surface`; the chosen one filled with ink. Lay several out in a wrapping row.
 */
@Composable
fun OptionChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, pill: Boolean = false) {
    val colors = LauWellTheme.colors
    val shape = if (pill) CircleShape else LauWellTheme.shapes.control
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(if (selected) colors.ink else colors.surface)
            .border(LauWellTheme.strokes.control, if (selected) colors.ink else colors.lineSoft, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style = LauWellTheme.typography.body.copy(
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) colors.surface else colors.ink,
            ),
            maxLines = 1,
        )
    }
}

/**
 * Adds something to a list ("Add a medication", design board 6; "Add “panto” as typed", board 10): a 1.5dp dashed
 * `pending` outline. With a [detail], the text sits left over it with a chevron; without, an icon and the text, centred.
 */
@Composable
fun DashedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    @DrawableRes icon: Int = R.drawable.ic_add,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val dash = colors.dose.pending
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (detail == null) 52.dp else 64.dp)
            .clip(RoundedCornerShape(10.dp))
            .drawBehind {
                val width = 1.5.dp.toPx()
                drawRoundRect(
                    color = dash,
                    topLeft = Offset(width / 2, width / 2),
                    size = Size(size.width - width, size.height - width),
                    cornerRadius = CornerRadius(10.dp.toPx()),
                    style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs, if (detail == null) Alignment.CenterHorizontally else Alignment.Start),
    ) {
        val label = type.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = colors.ink)
        if (detail == null) {
            LauWellIcon(icon, contentDescription = null, tint = colors.ink, size = 20.dp)
            BasicText(text, style = label, maxLines = 1)
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(text, style = label)
                BasicText(detail, style = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2))
            }
            LauWellIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = colors.ink2, size = 20.dp)
        }
    }
}

/**
 * A count set with − and + (an amount per take, "Every 2 days", "Up to 4 a day"; design board 11): two 40dp square
 * buttons around the [value] in Mono. A button is disabled while it can't step ([canDecrease], [canIncrease]).
 * [description] names the value for TalkBack ("1 tablet at 8:00 AM").
 */
@Composable
fun CountStepper(
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    canDecrease: Boolean = true,
    canIncrease: Boolean = true,
) {
    val colors = LauWellTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        StepButton(R.drawable.ic_remove, "One less, $description", onDecrease, canDecrease)
        BasicText(
            value,
            style = LauWellTheme.typography.metric.copy(fontSize = 18.sp, lineHeight = 22.sp, color = colors.ink, textAlign = TextAlign.Center),
            modifier = Modifier.widthIn(min = 44.dp),
            maxLines = 1,
        )
        StepButton(R.drawable.ic_add, "One more, $description", onIncrease, canIncrease)
    }
}

@Composable
private fun StepButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, enabled: Boolean) {
    val colors = LauWellTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(40.dp)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(shape)
            .background(colors.surface)
            .border(LauWellTheme.strokes.control, colors.lineSoft, shape)
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LauWellIcon(icon, contentDescription = label, tint = colors.ink, size = 20.dp)
    }
}

/**
 * Two or more views of one screen under its title ("Medications | History", design board 6): bold ink with a 3dp
 * underline for the selected one, `ink2` for the others, on a `lineSoft` hairline. A tab without its screen yet is
 * drawn at [DisabledAlpha] ([enabled]).
 */
@Composable
fun UnderlineTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: (Int) -> Boolean = { true },
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(colors.lineSoft, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            },
        horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xl),
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            val on = enabled(index)
            Box(
                Modifier
                    .height(44.dp)
                    .alpha(if (on) 1f else DisabledAlpha)
                    .drawBehind {
                        if (selected) {
                            val h = 3.dp.toPx()
                            drawRect(colors.ink, Offset(0f, size.height - h), Size(size.width, h))
                        }
                    }
                    .selectable(selected = selected, enabled = on, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    tab,
                    style = type.body.copy(
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) colors.ink else colors.ink2,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/** The small uppercase `ink2` label over a group of choices in a sheet or form ("LAST DAY", "REPEATS"). */
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text.uppercase(),
        style = LauWellTheme.typography.label.copy(color = LauWellTheme.colors.ink2),
        modifier = modifier
            .padding(bottom = LauWellTheme.spacing.xs)
            .semantics { heading() },
        maxLines = 1,
    )
}

/**
 * A label and its value on one line, with a `lineSoft` divider under it unless [last] (a medication's schedule,
 * design board 7; "Starts · Today", board 12). The [value] may hold Mono parts ([monoSpans]). With [onClick], the
 * value is followed by a chevron and the row opens something.
 */
@Composable
fun ValueRow(
    label: String,
    value: AnnotatedString,
    modifier: Modifier = Modifier,
    last: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val text = type.body.copy(fontSize = 15.sp, lineHeight = 20.sp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .drawBehind {
                if (!last) drawLine(colors.lineSoft, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            }
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm),
    ) {
        BasicText(label, style = text.copy(color = colors.ink2), maxLines = 1)
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(value, style = text.copy(fontWeight = FontWeight.Medium, color = colors.ink, textAlign = TextAlign.End))
            trailing?.invoke(this)
            if (onClick != null) LauWellIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = colors.ink2, size = 18.dp)
        }
    }
}

/** An outlined action that ends something ("End this medication", design board 7): full width, 48dp, in danger red. */
@Composable
fun DangerOutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LauWellTheme.colors
    val shape = LauWellTheme.shapes.control
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .border(LauWellTheme.strokes.control, colors.danger, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style = LauWellTheme.typography.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = colors.danger),
        )
    }
}
