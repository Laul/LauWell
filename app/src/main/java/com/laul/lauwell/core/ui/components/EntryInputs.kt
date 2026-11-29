package com.laul.lauwell.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.EntryTemplate
import com.laul.lauwell.core.entry.PreviousValue
import com.laul.lauwell.core.entry.Trend
import com.laul.lauwell.core.entry.severityComparison
import com.laul.lauwell.core.entry.severityWord
import com.laul.lauwell.core.ui.theme.LauWellTheme
import kotlin.math.roundToInt

/**
 * A symptom's severity, 0–10 (design board K): − and + around the value in Mono with "/10", the
 * step's word in the category `fg`, the comparison with the [previous] entry, then a meter of 11
 * steps you tap or drag across (a haptic tick per step). The previous entry is only a hint under the
 * meter: the stepper starts with no value, and stays empty until you set one.
 *
 * @param value the chosen step, or null before the first.
 */
@Composable
fun SeverityStepper(
    value: Int?,
    onValueChange: (Int) -> Unit,
    category: Category,
    previous: PreviousValue?,
    modifier: Modifier = Modifier,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val categoryColor = colors.forCategory(category)
    val scale = EntryTemplate.Severity.Scale
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(value)
    val onChange by rememberUpdatedState(onValueChange)
    val set: (Int) -> Unit = { step ->
        val n = step.coerceIn(scale)
        if (n != current) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            onChange(n)
        }
    }

    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // From no value, + goes to the first step (0); − waits for a value.
            StepButton(R.drawable.ic_remove, "Less", enabled = value != null && value > scale.first, category) { set(current!! - 1) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row {
                    BasicText(
                        value?.toString() ?: "–",
                        style = type.metricXl.copy(fontSize = 44.sp, lineHeight = 44.sp, color = colors.ink),
                        modifier = Modifier.alignByBaseline(),
                    )
                    BasicText(" /${scale.last}", style = type.metricSmall.copy(fontSize = 16.sp, color = colors.ink2), modifier = Modifier.alignByBaseline())
                }
                BasicText(
                    value?.let(::severityWord) ?: "Tap a step · 0 is no symptoms",
                    style = type.body.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (value != null) categoryColor.fg else colors.ink2,
                    ),
                    modifier = Modifier.padding(top = LauWellTheme.spacing.xxs),
                )
            }
            StepButton(R.drawable.ic_add, "More", enabled = value == null || value < scale.last, category) { set(current?.plus(1) ?: scale.first) }
        }
        ComparisonLine(value, previous)
        SeverityMeter(value, set, category, previous)
    }
}

/** "+2 vs yesterday · worse" with its arrow, once a value is set and there is a previous entry; an empty line of the same height otherwise. */
@Composable
private fun ComparisonLine(value: Int?, previous: PreviousValue?) {
    val colors = LauWellTheme.colors
    val comparison = if (value != null && previous != null) severityComparison(value, previous.value, previous.label) else null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 18.dp)
            .padding(top = 10.dp, bottom = LauWellTheme.spacing.md),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (comparison != null) {
            val icon = when (comparison.trend) {
                Trend.Same -> R.drawable.ic_trending_flat
                Trend.Worse -> R.drawable.ic_trending_up
                Trend.Better -> R.drawable.ic_trending_down
            }
            LauWellIcon(icon, contentDescription = null, tint = colors.ink2, size = 18.dp)
            BasicText(comparison.text, style = LauWellTheme.typography.body.copy(fontSize = 13.sp, color = colors.ink2))
        }
    }
}

/**
 * The 11 steps, 0 to 10: filled in the category `fg` up to the value, `tint` beyond; the value's step
 * taller with a ring. Tap or drag anywhere on it to set a step. The previous entry is marked under
 * its step ("yesterday 4").
 */
@Composable
private fun SeverityMeter(value: Int?, set: (Int) -> Unit, category: Category, previous: PreviousValue?) {
    val colors = LauWellTheme.colors
    val categoryColor = colors.forCategory(category)
    val scale = EntryTemplate.Severity.Scale
    val steps = scale.count()
    val gap = LauWellTheme.spacing.xxs
    val shape = LauWellTheme.shapes.meterStep
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val meterWidth = maxWidth
        val stepWidth = (meterWidth - gap * (steps - 1)) / steps
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MeterHeight)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Severity, 0 to 10"
                        stateDescription = value?.let { "$it, ${severityWord(it)}" } ?: "Not set"
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            (value ?: scale.first).toFloat(),
                            scale.first.toFloat()..scale.last.toFloat(),
                            steps = steps - 2,
                        )
                        setProgress { target ->
                            set(target.roundToInt())
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        fun stepAt(x: Float) = (x / size.width * steps).toInt()
                        detectTapGestures { set(stepAt(it.x)) }
                    }
                    .pointerInput(Unit) {
                        fun stepAt(x: Float) = (x / size.width * steps).toInt()
                        detectHorizontalDragGestures(onDragStart = { set(stepAt(it.x)) }) { change, _ -> set(stepAt(change.position.x)) }
                    },
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                scale.forEach { n ->
                    val filled = value != null && n <= value
                    if (n == value) {
                        // The chosen step: taller, with a ring set off by a gap of the card's colour.
                        Box(
                            Modifier
                                .weight(1f)
                                .height(MeterHeight)
                                .border(2.dp, categoryColor.fg, shape)
                                .padding(3.dp)
                                .clip(shape)
                                .background(categoryColor.fg),
                        )
                    } else {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(StepHeight)
                                .clip(shape)
                                .background(if (filled) categoryColor.fg else categoryColor.tint),
                        )
                    }
                }
            }
            // The previous entry under its step, or the same space left empty.
            Box(Modifier.fillMaxWidth().height(HintHeight)) {
                if (previous != null) {
                    val centre = (stepWidth + gap) * (previous.value - scale.first) + stepWidth / 2
                    Canvas(Modifier.offset(x = centre - 6.dp, y = 4.dp).size(width = 12.dp, height = 7.dp)) {
                        drawPath(
                            Path().apply {
                                moveTo(size.width / 2, 0f)
                                lineTo(size.width, size.height)
                                lineTo(0f, size.height)
                                close()
                            },
                            colors.ink2,
                        )
                    }
                    val labelWidth = HintWidth
                    val left = (centre - labelWidth / 2).coerceIn(0.dp, meterWidth - labelWidth)
                    BasicText(
                        "${previous.label} ${previous.value}",
                        style = LauWellTheme.typography.metricSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Normal, color = colors.ink2, textAlign = TextAlign.Center),
                        modifier = Modifier.offset(x = left, y = 14.dp).width(labelWidth),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** A 56dp − or + button: category stroke on `surface`, faded when it can't step further. */
@Composable
private fun StepButton(@DrawableRes icon: Int, label: String, enabled: Boolean, category: Category, onClick: () -> Unit) {
    val colors = LauWellTheme.colors
    val shape = LauWellTheme.shapes.stepButton
    Box(
        modifier = Modifier
            .size(56.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(shape)
            .border(LauWellTheme.strokes.control, colors.forCategory(category).stroke, shape)
            .background(colors.surface)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LauWellIcon(icon, contentDescription = label, tint = colors.ink, size = 28.dp)
    }
}

private val MeterHeight = 30.dp
private val StepHeight = 22.dp
private val HintHeight = 36.dp
private val HintWidth = 96.dp

private val FaceIcons = listOf(
    R.drawable.ic_sentiment_very_dissatisfied,
    R.drawable.ic_sentiment_dissatisfied,
    R.drawable.ic_sentiment_neutral,
    R.drawable.ic_sentiment_satisfied,
    R.drawable.ic_sentiment_very_satisfied,
)

/**
 * A self-rating as five faces (mood, design board K): outlined in the category stroke, the chosen
 * one filled in `fg`; under them "Low", the chosen step's word, and "High".
 *
 * @param words one per step of [scale], lowest first.
 */
@Composable
fun FaceRating(
    value: Int?,
    onValueChange: (Int) -> Unit,
    category: Category,
    scale: IntRange,
    words: List<String>,
    modifier: Modifier = Modifier,
) {
    require(scale.count() == FaceIcons.size && words.size == FaceIcons.size) { "Faces have ${FaceIcons.size} steps" }
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val categoryColor = colors.forCategory(category)
    val shape = LauWellTheme.shapes.field
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            scale.forEachIndexed { index, n ->
                val selected = n == value
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(shape)
                        .background(if (selected) categoryColor.fg else colors.surface)
                        .border(LauWellTheme.strokes.control, if (selected) categoryColor.fg else categoryColor.stroke, shape)
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { onValueChange(n) }),
                    contentAlignment = Alignment.Center,
                ) {
                    LauWellIcon(FaceIcons[index], contentDescription = words[index], tint = if (selected) colors.bg else categoryColor.fg, size = 28.dp)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Low", style = type.caption.copy(fontSize = 11.5.sp, color = colors.ink2))
            BasicText(
                value?.let { words[it - scale.first] }.orEmpty(),
                style = type.caption.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colors.ink, textAlign = TextAlign.Center),
                modifier = Modifier.weight(1f),
            )
            BasicText("High", style = type.caption.copy(fontSize = 11.5.sp, color = colors.ink2))
        }
    }
}

/**
 * One value typed in (blood pressure; design boards H and I, "data first and large"): an 88dp box, the
 * [label] at the top, the number in Mono 32 and its [unit] at the bottom. [text] is what was typed; the
 * caller parses it.
 */
@Composable
fun NumberField(
    label: String,
    unit: String,
    text: String,
    onTextChange: (String) -> Unit,
    category: Category,
    modifier: Modifier = Modifier,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val shape = LauWellTheme.shapes.field
    Column(
        modifier = modifier
            .height(88.dp)
            .clip(shape)
            .border(LauWellTheme.strokes.control, colors.forCategory(category).stroke, shape)
            .background(colors.surface)
            .padding(horizontal = LauWellTheme.spacing.panel, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(label, style = type.caption.copy(color = colors.ink2))
        Row {
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = type.metricLarge.copy(fontSize = 32.sp, lineHeight = 40.sp, color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .alignByBaseline()
                    .width(IntrinsicSize.Min)
                    .widthIn(min = 24.dp)
                    .semantics { contentDescription = "$label in $unit" },
                decorationBox = { field ->
                    if (text.isEmpty()) BasicText("–", style = type.metricLarge.copy(fontSize = 32.sp, lineHeight = 40.sp, color = colors.ink2))
                    field()
                },
            )
            if (unit.isNotEmpty()) {
                BasicText(" $unit", style = type.caption.copy(color = colors.ink2), modifier = Modifier.alignByBaseline())
            }
        }
    }
}
