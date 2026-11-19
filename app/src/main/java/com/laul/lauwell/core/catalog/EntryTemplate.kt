package com.laul.lauwell.core.catalog

/**
 * How a metric is logged by hand: the form engine draws one entry card (Add records) or one bottom
 * sheet from it (Notion: *Form engine*, design canvas board K). Adding a loggable metric means naming
 * its template in its [MetricDefinition], never a new form.
 */
sealed interface EntryTemplate {

    /**
     * A symptom's severity on 0–10, 0 meaning no symptom (Notion → Decisions Tracker: *Symptom
     * ratings are 0–10*): a stepper with − / + and an 11-step meter. One quantity with [Scale].
     */
    data object Severity : EntryTemplate {
        val Scale: IntRange = 0..10
    }

    /**
     * A self-rating as a row of five faces, one per step of the quantity's scale (mood 1–5). [words]
     * name each step, lowest first ("Awful" … "Great"); the chosen one shows between "Low" and "High".
     */
    data class Faces(val words: List<String>) : EntryTemplate {
        init {
            require(words.size == Steps) { "Faces have $Steps steps, one face each" }
        }

        companion object {
            const val Steps = 5
        }
    }

    /** One number field per quantity, in order, each with its label and unit (blood pressure). */
    data object Numbers : EntryTemplate
}

/** Fails when [template] doesn't fit [quantities]; checked by [MetricDefinition]. */
internal fun requireFits(template: EntryTemplate, quantities: List<Quantity>, id: MetricId) {
    when (template) {
        EntryTemplate.Severity -> require(quantities.singleOrNull()?.scale == EntryTemplate.Severity.Scale) {
            "$id: a severity is one quantity on 0..10"
        }
        is EntryTemplate.Faces -> {
            val scale = quantities.singleOrNull()?.scale
            require(scale != null && template.words.size == scale.count()) { "$id: faces need one quantity and a word per step" }
        }
        EntryTemplate.Numbers -> require(quantities.isNotEmpty() && quantities.all { it.scale == null }) {
            "$id: number fields need quantities without a scale"
        }
    }
}
