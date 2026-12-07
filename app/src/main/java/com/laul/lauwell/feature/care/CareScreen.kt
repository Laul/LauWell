package com.laul.lauwell.feature.care

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.laul.lauwell.core.catalog.ToggleKey
import com.laul.lauwell.core.ui.components.AppHeader
import com.laul.lauwell.core.ui.components.ScreenColumn
import com.laul.lauwell.core.ui.components.SectionCard
import com.laul.lauwell.core.ui.components.monoSpans
import com.laul.lauwell.core.ui.theme.LauWellTheme

/**
 * The Care tab's main screen (design board 5): one card per [CareSection]. A card opens its section through
 * [onOpen]; a section missing from it has no screen yet, so its card doesn't open. [content] holds what a section
 * has to show; without it the card shows the section's empty line.
 */
@Composable
fun CareScreen(
    onOpenSettings: () -> Unit,
    onOpen: Map<CareSection, () -> Unit> = emptyMap(),
    content: Map<CareSection, CareCardContent> = emptyMap(),
    switchedOff: Set<ToggleKey> = emptySet(),
) {
    Column(Modifier.fillMaxSize()) {
        AppHeader(title = "Care", onOpenSettings = onOpenSettings)
        ScreenColumn(Modifier.weight(1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm)) {
                visibleCareSections(switchedOff).forEach { section ->
                    val card = content[section]
                    SectionCard(
                        icon = section.icon,
                        title = section.title,
                        summary = monoSpans(card?.summary ?: section.emptySummary),
                        category = section.category,
                        onClick = onOpen[section],
                        progress = card?.progress,
                        progressDescription = card?.progressDescription.orEmpty(),
                        footer = card?.footer?.let { monoSpans(it) },
                    )
                }
            }
        }
    }
}

@Preview(name = "Care light", widthDp = 390, heightDp = 760)
@Preview(name = "Care dark", widthDp = 390, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CareScreenPreview() {
    LauWellTheme {
        // Design board 5's sample day; times in 12h as on every screen.
        Column(Modifier.fillMaxSize().background(LauWellTheme.colors.bg)) {
            CareScreen(
                onOpenSettings = {},
                onOpen = mapOf(CareSection.Medications to {}),
                content = mapOf(
                    CareSection.Medications to CareCardContent(
                        summary = "{2} of {5} taken today",
                        progress = 0.4f,
                        progressDescription = "2 of 5 taken",
                        footer = "Next · Melatonin 3 mg · {8:00 PM}",
                    ),
                    CareSection.Ostomy to CareCardContent("Next pouch change · Fri 4 Dec"),
                    CareSection.Appointments to CareCardContent("Next · Thu 10 Dec · {10:30 AM}"),
                ),
            )
        }
    }
}
