package com.laul.lauwell.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.ui.theme.LauWellTheme

/** The glyph standing for a whole category (Add records' accordions, design board K). */
@DrawableRes
fun categoryIcon(category: Category): Int = when (category) {
    Category.Vitals -> R.drawable.ic_monitor_heart
    Category.Labs -> R.drawable.ic_labs
    Category.MedicalRecords -> R.drawable.ic_folder
    Category.Lifestyle -> R.drawable.ic_sentiment_satisfied
    Category.Symptoms -> R.drawable.ic_healing
    Category.Treatments -> R.drawable.ic_medication
    Category.Ostomy -> R.drawable.ic_water_drop
    Category.HealthcareResources -> R.drawable.ic_medical_services
}

/**
 * A metric to pick in Add records (design board K): outlined in the category stroke on `surface`;
 * once selected, filled in the category `fg` with a check.
 */
@Composable
fun SelectChip(
    label: String,
    selected: Boolean,
    onToggle: () -> Unit,
    category: Category,
    modifier: Modifier = Modifier,
) {
    val colors = LauWellTheme.colors
    val categoryColor = colors.forCategory(category)
    val shape = LauWellTheme.shapes.field
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(if (selected) categoryColor.fg else colors.surface)
            .border(LauWellTheme.strokes.control, if (selected) categoryColor.fg else categoryColor.stroke, shape)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (selected) LauWellIcon(R.drawable.ic_check, contentDescription = null, tint = colors.bg, size = 17.dp)
        BasicText(
            label,
            style = LauWellTheme.typography.item.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = if (selected) colors.bg else colors.ink),
            maxLines = 1,
        )
    }
}

/** A category's or a metric's icon on its `tint` square, in its `fg` (accordion headers, search rows). */
@Composable
fun CategoryTile(@DrawableRes icon: Int, category: Category, size: Dp, iconSize: Dp, modifier: Modifier = Modifier) {
    val categoryColor = LauWellTheme.colors.forCategory(category)
    Box(
        modifier = modifier
            .size(size)
            .clip(LauWellTheme.shapes.tile)
            .background(categoryColor.tint),
        contentAlignment = Alignment.Center,
    ) {
        LauWellIcon(icon, contentDescription = null, tint = categoryColor.fg, size = iconSize)
    }
}
