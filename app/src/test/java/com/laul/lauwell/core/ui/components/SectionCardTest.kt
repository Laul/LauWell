package com.laul.lauwell.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SectionCardTest {

    @Test
    fun `braces mark the Mono parts, an unclosed one stays as text`() {
        assertEquals(listOf("2" to true, " of " to false, "5" to true, " taken today" to false), monoParts("{2} of {5} taken today"))
        assertEquals(listOf("No medications yet" to false), monoParts("No medications yet"))
        assertEquals(listOf("Next · {8:00" to false), monoParts("Next · {8:00"))
    }
}
