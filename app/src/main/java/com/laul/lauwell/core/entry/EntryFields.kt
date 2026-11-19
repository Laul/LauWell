package com.laul.lauwell.core.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.laul.lauwell.core.catalog.EntryTemplate
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.Quantity
import com.laul.lauwell.core.record.formatValue
import com.laul.lauwell.core.ui.components.FaceRating
import com.laul.lauwell.core.ui.components.NumberField
import com.laul.lauwell.core.ui.components.SeverityStepper
import kotlin.math.roundToInt

/**
 * The inputs of one entry, drawn from [metric]'s [EntryTemplate]: the body of an Add records card and
 * of the quick-log sheet alike. [values] are keyed by `Quantity.key`, a key absent until set; each
 * change hands back the whole map. [previous] is the last entry, shown as the stepper's hint.
 */
@Composable
fun EntryFields(
    metric: MetricDefinition,
    values: Map<String, Double>,
    onValuesChange: (Map<String, Double>) -> Unit,
    modifier: Modifier = Modifier,
    previous: PreviousValue? = null,
) {
    val template = requireNotNull(metric.entry) { "${metric.id} can't be logged by hand" }
    when (template) {
        EntryTemplate.Severity -> {
            val key = metric.quantities.single().key
            SeverityStepper(
                value = values[key]?.roundToInt(),
                onValueChange = { onValuesChange(mapOf(key to it.toDouble())) },
                category = metric.category,
                previous = previous,
                modifier = modifier,
            )
        }
        is EntryTemplate.Faces -> {
            val quantity = metric.quantities.single()
            FaceRating(
                value = values[quantity.key]?.roundToInt(),
                onValueChange = { onValuesChange(mapOf(quantity.key to it.toDouble())) },
                category = metric.category,
                scale = requireNotNull(quantity.scale),
                words = template.words,
                modifier = modifier,
            )
        }
        EntryTemplate.Numbers -> Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            metric.quantities.forEach { quantity ->
                // What was typed, kept as text so "12." or an empty field survive until the number is whole.
                var text by remember(metric.id, quantity.key) { mutableStateOf(values[quantity.key]?.let { formatValue(it, quantity.precision) }.orEmpty()) }
                NumberField(
                    label = quantity.label,
                    unit = quantity.unit,
                    text = text,
                    onTextChange = { typed ->
                        val cleaned = numberText(typed, quantity) ?: return@NumberField
                        text = cleaned
                        val number = cleaned.toDoubleOrNull()
                        onValuesChange(if (number == null) values - quantity.key else values + (quantity.key to number))
                    },
                    category = metric.category,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * [typed] as a number field accepts it: digits, and one decimal point when [quantity] has decimals
 * (a comma counts as one), at most [MaxDigits] digits. Null refuses the keystroke.
 */
internal fun numberText(typed: String, quantity: Quantity): String? {
    val text = typed.replace(',', '.')
    val allowed = if (quantity.precision > 0) Regex("\\d*(\\.\\d{0,${quantity.precision}})?") else Regex("\\d*")
    return text.takeIf { it.matches(allowed) && it.count(Char::isDigit) <= MaxDigits }
}

private const val MaxDigits = 6
