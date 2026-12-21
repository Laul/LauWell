package com.laul.lauwell.core.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.common.dayClockTime
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * "Another time…" of the record menu, on Today and in History (decision "Recording a dose", 2026-12-19): when the dose
 * scheduled at [scheduled] was taken, as a day (the strip, a week in view, scrolling back to older weeks) and a time (the
 * drums). It opens on the dose's own day and time, so a dose taken a little late needs a small turn; nothing after the
 * time it was opened can be saved. Null [scheduled] hides it.
 */
@Composable
fun DoseTimeSheet(
    scheduled: LocalDateTime?,
    name: String,
    strength: String?,
    now: () -> LocalDateTime,
    onDismiss: () -> Unit,
    onSave: (LocalDateTime) -> Unit,
) {
    LauWellBottomSheet(visible = scheduled != null, onDismissRequest = onDismiss) {
        if (scheduled == null) return@LauWellBottomSheet
        val colors = LauWellTheme.colors
        val type = LauWellTheme.typography
        val opened = remember(scheduled) { now().truncatedTo(ChronoUnit.MINUTES) }
        var day by remember(scheduled) { mutableStateOf(minOf(scheduled.toLocalDate(), opened.toLocalDate())) }
        var time by remember(scheduled) { mutableStateOf(drumTime(scheduled.toLocalTime())) }
        val at = day.atTime(time)
        val canSave = !at.isAfter(opened)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column {
                BasicText(name, style = type.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = colors.ink))
                strength?.takeIf { it.isNotBlank() }?.let {
                    BasicText(it, style = type.metricSmall.copy(fontSize = 13.sp, color = colors.ink2))
                }
            }
            Column {
                FieldLabel("Taken on")
                DayStrip(
                    day = day,
                    onDayChange = { day = it },
                    category = Category.Treatments,
                    today = opened.toLocalDate(),
                    firstDay = sheetFirstDay(scheduled, opened.toLocalDate()),
                    visibleDays = 7,
                )
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Drums(time, { time = it }, onClose = {}, category = Category.Treatments, drums = DrumsSize.Large)
            }
            BasicText(
                if (canSave) "Taken ${dayClockTime(at)}" else "That's later than now",
                style = type.caption.copy(fontSize = 13.sp, color = if (canSave) colors.ink2 else colors.dose.late),
            )
            // Both 52dp tall, as in the course end sheet: Cancel a third, Save two thirds.
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StrokeButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f).height(52.dp))
                FilledButton("Save", onClick = { onSave(at) }, enabled = canSave, modifier = Modifier.weight(2f))
            }
        }
    }
}

/**
 * The oldest day the sheet offers: as far back as any date strip ([StripDaysBack] days before [today]), or the day
 * before the dose's if that is older (an early-morning dose taken the night before).
 */
internal fun sheetFirstDay(scheduled: LocalDateTime, today: LocalDate): LocalDate =
    minOf(scheduled.toLocalDate().minusDays(1), today.minusDays(StripDaysBack))

@Preview(name = "Dose time sheet light", widthDp = 390, heightDp = 700)
@Preview(name = "Dose time sheet dark", widthDp = 390, heightDp = 700, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DoseTimeSheetPreview() {
    LauWellTheme {
        Box(Modifier.background(LauWellTheme.colors.bg)) {
            val scheduled = LocalDate.of(2026, 12, 2).atTime(LocalTime.of(20, 0))
            DoseTimeSheet(scheduled, "Magnesium", "200 mg", now = { scheduled.plusDays(2).withHour(10) }, onDismiss = {}, onSave = {})
        }
    }
}
