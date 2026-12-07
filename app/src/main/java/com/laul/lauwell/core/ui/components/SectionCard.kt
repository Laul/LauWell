package com.laul.lauwell.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.ui.theme.LauWellTheme

/**
 * A card that opens a section of a tab (Care main screen, design board 5): a 40dp icon tile in the [category]
 * color, the [title] and a one-line [summary], a chevron; below, optionally, a progress bar and a [footer] line.
 * In a panel's fill and hairline. Not clickable, and without the chevron, while [onClick] is null (the section's
 * screen isn't built yet).
 *
 * @param summary and [footer] may hold Mono spans for their numbers and times ([monoSpans]).
 * @param progressDescription read out for the bar, e.g. "2 of 5 taken".
 */
@Composable
fun SectionCard(
    @DrawableRes icon: Int,
    title: String,
    summary: AnnotatedString,
    category: Category,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    progressDescription: String = "",
    footer: AnnotatedString? = null,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val shape = LauWellTheme.shapes.panel
    val small = type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, color = colors.ink2)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel)
            .border(LauWellTheme.strokes.hairline, colors.panelLine, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {}
            .padding(LauWellTheme.spacing.panel),
        verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm)) {
            MetricIconTile(icon, category, size = 40.dp, iconSize = 22.dp)
            Column(Modifier.weight(1f)) {
                BasicText(title, style = type.title.copy(color = colors.ink), maxLines = 1)
                BasicText(summary, style = small, maxLines = 2)
            }
            if (onClick != null) LauWellIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = colors.ink2, size = 20.dp)
        }
        if (progress != null) ProgressBar(progress, colors.forCategory(category).fg, progressDescription)
        if (footer != null) BasicText(footer, style = small, maxLines = 1)
    }
}

/** [text] with each part between `{` and `}` set in the Mono of metric values: "{2} of {5} taken today". */
@Composable
fun monoSpans(text: String): AnnotatedString {
    val metric = LauWellTheme.typography.metricSmall
    val mono = SpanStyle(fontFamily = metric.fontFamily, fontWeight = metric.fontWeight)
    return buildAnnotatedString {
        monoParts(text).forEach { (part, isMono) -> if (isMono) withStyle(mono) { append(part) } else append(part) }
    }
}

/** [text] cut into its parts, each with whether it was between `{` and `}`; an unclosed `{` stays as text. */
internal fun monoParts(text: String): List<Pair<String, Boolean>> {
    val parts = mutableListOf<Pair<String, Boolean>>()
    var rest = text
    while (rest.isNotEmpty()) {
        val open = rest.indexOf('{')
        val close = if (open >= 0) rest.indexOf('}', open) else -1
        if (close < 0) {
            parts += rest to false
            break
        }
        if (open > 0) parts += rest.substring(0, open) to false
        parts += rest.substring(open + 1, close) to true
        rest = rest.substring(close + 1)
    }
    return parts
}
