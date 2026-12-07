package com.laul.lauwell.feature.care

import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.catalog.ToggleKey
import org.junit.Assert.assertEquals
import org.junit.Test

class CareSectionsTest {

    @Test
    fun `four cards in the design's order, a switched-off category's left out`() {
        assertEquals(
            listOf(CareSection.Medications, CareSection.Ostomy, CareSection.Appointments, CareSection.Suppliers),
            visibleCareSections(emptySet()),
        )
        assertEquals(
            listOf(CareSection.Medications, CareSection.Appointments, CareSection.Suppliers),
            visibleCareSections(setOf(ToggleKey.OfCategory(Category.Ostomy))),
        )
    }
}
