package com.laul.lauwell.feature.add

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.MetricDefinition
import com.laul.lauwell.core.catalog.MetricId
import com.laul.lauwell.core.catalog.MetricRegistry
import com.laul.lauwell.core.common.AppResult
import com.laul.lauwell.core.di.appViewModel
import com.laul.lauwell.core.entry.EntryFields
import com.laul.lauwell.core.ui.components.CategoryLine
import com.laul.lauwell.core.ui.components.CategoryTile
import com.laul.lauwell.core.ui.components.DateTimeRow
import com.laul.lauwell.core.ui.components.FilledButton
import com.laul.lauwell.core.ui.components.IconAction
import com.laul.lauwell.core.ui.components.LauWellBottomSheet
import com.laul.lauwell.core.ui.components.LauWellIcon
import com.laul.lauwell.core.ui.components.Panel
import com.laul.lauwell.core.ui.components.PanelDivider
import com.laul.lauwell.core.ui.components.QuietButton
import com.laul.lauwell.core.ui.components.SelectChip
import com.laul.lauwell.core.ui.components.categoryIcon
import com.laul.lauwell.core.ui.theme.LauWellTheme
import java.time.Clock
import java.time.LocalDate

/**
 * Add records (design board K), opened by the "+" in a tab's header, outside the tabs: pick one or
 * more metrics (search, Frequent, one accordion per category), then fill one card per metric and
 * save them together. [from] decides which accordions start open. Closes with [onClose], also once
 * the entries are saved.
 */
@Composable
fun AddRecordsScreen(from: AddFrom, onClose: () -> Unit) {
    val viewModel = appViewModel { AddRecordsViewModel(toggleRepository, recordRepository, Clock.systemDefaultZone(), from) }
    val step by viewModel.step.collectAsStateWithLifecycle()
    val values by viewModel.values.collectAsStateWithLifecycle()
    var confirmDiscard by remember { mutableStateOf(false) }

    when (step) {
        AddRecordsViewModel.Step.Pick -> PickStep(viewModel, onClose)
        AddRecordsViewModel.Step.Enter -> {
            // Back keeps the selection; it asks first when a card holds something.
            val back = { if (values.isEmpty()) viewModel.backToPicker(discard = false) else confirmDiscard = true }
            BackHandler(onBack = back)
            EnterStep(viewModel, onBack = back, onSaved = onClose)
        }
    }
    DiscardSheet(
        visible = confirmDiscard,
        detail = "Going back clears the values in your cards. The metrics stay selected.",
        onDiscard = {
            confirmDiscard = false
            viewModel.backToPicker(discard = true)
        },
        onKeep = { confirmDiscard = false },
    )
}

/** "Discard what you entered?": asked before leaving cards that hold a value. */
@Composable
internal fun DiscardSheet(visible: Boolean, detail: String, onDiscard: () -> Unit, onKeep: () -> Unit) {
    LauWellBottomSheet(visible = visible, onDismissRequest = onKeep) {
        val colors = LauWellTheme.colors
        val type = LauWellTheme.typography
        Column(verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xxs)) {
            BasicText("Discard what you entered?", style = type.headline.copy(fontSize = 22.sp, color = colors.ink))
            BasicText(detail, style = type.body.copy(color = colors.ink2))
        }
        Column {
            FilledButton("Discard", onClick = onDiscard)
            QuietButton("Keep editing", onClick = onKeep)
        }
    }
}

/** Step 1: search, Frequent, the category accordions, and "Log N metrics". */
@Composable
private fun PickStep(viewModel: AddRecordsViewModel, onClose: () -> Unit) {
    val loggable by viewModel.loggable.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val expanded by viewModel.expanded.collectAsStateWithLifecycle()
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    // A metric is ticked while it has a card, whatever the card's day.
    val selected = cards.map { it.metric }.distinct()
    val spacing = LauWellTheme.spacing

    ScreenWithBottomButton(
        title = "Add records",
        leading = { IconAction(R.drawable.ic_close, "Close", onClose) },
        button = {
            if (cards.isEmpty()) {
                FilledButton("Select one or more metrics", onClick = {}, enabled = false)
            } else {
                FilledButton("${logLabel(selected.size)}  →", onClick = viewModel::startEntry)
            }
        },
    ) {
        SearchField(query, viewModel::setQuery)
        if (query.isNotBlank()) {
            SearchResults(searchMetrics(query, loggable), query, selected, viewModel::toggleSelected)
        } else {
            val frequent = frequent(loggable)
            if (frequent.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    SmallLabel("Frequent")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        frequent.forEach { metric ->
                            SelectChip(metric.label, metric.id in selected, { viewModel.toggleSelected(metric.id) }, metric.category)
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                categoryGroups(loggable).forEach { group ->
                    CategoryAccordion(
                        group = group,
                        open = group.category in expanded,
                        selected = selected,
                        onToggleOpen = { viewModel.toggleExpanded(group.category) },
                        onToggle = viewModel::toggleSelected,
                    )
                }
            }
        }
    }
}

/** Step 2: one card per selected metric, then "Save N entries" (the cards with a value). */
@Composable
private fun EnterStep(viewModel: AddRecordsViewModel, onBack: () -> Unit, onSaved: () -> Unit) {
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val values by viewModel.values.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    val count = filled(cards, values).size

    ScreenWithBottomButton(
        title = logLabel(cards.map { it.metric }.distinct().size),
        leading = { IconAction(R.drawable.ic_arrow_back, "Back", onBack) },
        button = { SaveButton(count, viewModel, onSaved, onError = { error = it }) },
    ) {
        error?.let { BasicText(it, style = LauWellTheme.typography.caption.copy(color = LauWellTheme.colors.ink2)) }
        EntryCards(cardOrder(cards), values, viewModel)
    }
}

/** One card per [cards], in the order given; [onDayPicked] hears a day picked in a card's strip (the Fold's table follows). */
@Composable
internal fun EntryCards(
    cards: List<Card>,
    values: Map<Int, Map<String, Double>>,
    viewModel: AddRecordsViewModel,
    onDayPicked: (LocalDate) -> Unit = {},
) {
    val today = viewModel.today()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cards.forEach { card ->
            val metric = MetricRegistry[card.metric] ?: return@forEach
            key(card.id) { EntryCard(card, metric, values[card.id].orEmpty(), viewModel, today, onDayPicked) }
        }
    }
}

/** "Save N entries" ([count] cards with a value), or "Enter a value to save" while none has one. */
@Composable
internal fun SaveButton(count: Int, viewModel: AddRecordsViewModel, onSaved: () -> Unit, onError: (String) -> Unit) {
    FilledButton(
        text = if (count == 0) "Enter a value to save" else saveLabel(count),
        onClick = {
            when (val result = viewModel.save()) {
                is AppResult.Success -> onSaved()
                is AppResult.Error -> onError(result.message ?: "Couldn't save. Try again.")
                AppResult.Loading -> Unit
            }
        },
        enabled = count > 0,
    )
}

/**
 * One card (boards H and I): category line and ×, the metric's name, its inputs from the form engine
 * first and large, then when it was taken ([DateTimeRow]: the card's day, and its time if one is set).
 */
@Composable
internal fun EntryCard(
    card: Card,
    metric: MetricDefinition,
    values: Map<String, Double>,
    viewModel: AddRecordsViewModel,
    today: LocalDate,
    onDayPicked: (LocalDate) -> Unit = {},
) {
    val colors = LauWellTheme.colors
    val previous by remember(metric.id) { viewModel.previous(metric) }.collectAsStateWithLifecycle(null)
    Panel(contentPadding = PaddingValues(LauWellTheme.spacing.panel)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
            CategoryLine(metric.category, metric.category.label, Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(LauWellTheme.shapes.control)
                    .clickable(role = Role.Button, onClickLabel = "Remove ${metric.label}") { viewModel.drop(card.id) },
                contentAlignment = Alignment.Center,
            ) {
                LauWellIcon(R.drawable.ic_close, contentDescription = "Remove ${metric.label}", tint = colors.ink2, size = 20.dp)
            }
        }
        BasicText(
            metric.label,
            style = LauWellTheme.typography.item.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.ink),
            modifier = Modifier.padding(bottom = 10.dp),
        )
        EntryFields(metric, values, onValuesChange = { viewModel.setValues(card.id, it) }, previous = previous)
        DateTimeRow(
            day = card.day,
            onDayChange = {
                viewModel.setDay(card.id, it)
                onDayPicked(it)
            },
            time = card.time,
            onTimeChange = { viewModel.setTime(card.id, it) },
            category = metric.category,
            today = today,
            modifier = Modifier.padding(top = LauWellTheme.spacing.md),
        )
    }
}

/** A full screen outside the tabs: header (a leading action and the title), scrolling content, a bottom bar with one button. */
@Composable
internal fun ScreenWithBottomButton(
    title: String,
    leading: @Composable () -> Unit,
    button: @Composable () -> Unit,
    eyebrow: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LauWellTheme.colors
    val spacing = LauWellTheme.spacing
    Column(Modifier.fillMaxSize().background(colors.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = spacing.xs, end = spacing.lg, top = spacing.xs, bottom = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            leading()
            Column {
                eyebrow?.let { BasicText(it.uppercase(), style = LauWellTheme.typography.label.copy(color = colors.ink2), maxLines = 1) }
                BasicText(title, style = LauWellTheme.typography.headline.copy(fontSize = 26.sp, color = colors.ink), modifier = Modifier.semantics { heading() })
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.lg, end = spacing.lg, top = spacing.xs, bottom = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
            content = content,
        )
        Box(Modifier.fillMaxWidth().height(LauWellTheme.strokes.hairline).background(colors.panelLine))
        Box(Modifier.fillMaxWidth().padding(start = spacing.lg, end = spacing.lg, top = spacing.sm, bottom = spacing.lg)) { button() }
    }
}

/** "Search a metric, e.g. “BP”": a 48dp field, ink outline while typing, × to clear. */
@Composable
internal fun SearchField(query: String, onChange: (String) -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val shape = LauWellTheme.shapes.field
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(colors.surface)
            .border(if (focused) LauWellTheme.strokes.control else LauWellTheme.strokes.hairline, if (focused) colors.ink else colors.lineSoft, shape)
            .padding(start = 14.dp, end = LauWellTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LauWellIcon(R.drawable.ic_search, contentDescription = null, tint = colors.ink2, size = 22.dp)
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = type.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.ink),
            interactionSource = interaction,
            modifier = Modifier.weight(1f),
            decorationBox = { field ->
                if (query.isEmpty()) BasicText("Search a metric, e.g. “BP”", style = type.body.copy(color = colors.ink2), maxLines = 1)
                field()
            },
        )
        if (query.isNotEmpty()) IconAction(R.drawable.ic_close, "Clear the search", onClick = { onChange("") })
    }
}

/** "4 MATCHES", then one row per metric across all categories; a tap picks or unpicks it. */
@Composable
private fun SearchResults(matches: List<SearchMatch>, query: String, selected: List<MetricId>, onToggle: (MetricId) -> Unit) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs)) {
        SmallLabel("${matches.size} ${if (matches.size == 1) "match" else "matches"}")
        if (matches.isEmpty()) {
            BasicText("No metric matches “${query.trim()}”.", style = type.body.copy(color = colors.ink2))
            return@Column
        }
        Panel(contentPadding = PaddingValues(0.dp)) {
            matches.forEachIndexed { index, (metric, alias) ->
                if (index > 0) PanelDivider()
                val isSelected = metric.id in selected
                val categoryColor = colors.forCategory(metric.category)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .toggleable(value = isSelected, role = Role.Checkbox, onValueChange = { onToggle(metric.id) })
                        .padding(horizontal = LauWellTheme.spacing.panel),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm),
                ) {
                    CategoryTile(metric.icon, metric.category, size = 38.dp, iconSize = 22.dp)
                    Column(Modifier.weight(1f)) {
                        BasicText(metric.label, style = type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.ink), maxLines = 1)
                        BasicText(
                            metric.category.label + (alias?.let { " · also “$it”" } ?: ""),
                            style = type.caption.copy(fontSize = 12.5.sp, color = colors.ink2),
                            maxLines = 1,
                        )
                    }
                    LauWellIcon(
                        if (isSelected) R.drawable.ic_check_circle else R.drawable.ic_radio_button_unchecked,
                        contentDescription = null,
                        tint = if (isSelected) categoryColor.fg else colors.lineSoft,
                        size = 28.dp,
                    )
                }
            }
        }
    }
}

/** A category's card: tile, name, how many of its metrics are picked, and its chips when open. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryAccordion(
    group: CategoryGroup,
    open: Boolean,
    selected: List<MetricId>,
    onToggleOpen: () -> Unit,
    onToggle: (MetricId) -> Unit,
) {
    val colors = LauWellTheme.colors
    val type = LauWellTheme.typography
    val categoryColor = colors.forCategory(group.category)
    val count = group.metrics.count { it.id in selected }
    Panel(contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clickable(role = Role.Button, onClickLabel = if (open) "Close ${group.category.label}" else "Open ${group.category.label}", onClick = onToggleOpen)
                .padding(horizontal = LauWellTheme.spacing.panel),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryTile(categoryIcon(group.category), group.category, size = 36.dp, iconSize = 21.dp)
            Spacer(Modifier.width(LauWellTheme.spacing.sm))
            BasicText(group.category.label, style = type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.ink))
            if (count > 0) {
                BasicText(
                    count.toString(),
                    style = type.metricSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.bg),
                    modifier = Modifier
                        .padding(start = LauWellTheme.spacing.xs)
                        .clip(LauWellTheme.shapes.field)
                        .background(categoryColor.fg)
                        .padding(horizontal = LauWellTheme.spacing.xs, vertical = 2.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            LauWellIcon(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more, contentDescription = null, tint = colors.ink2, size = 24.dp)
        }
        if (open) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(start = LauWellTheme.spacing.panel, end = LauWellTheme.spacing.panel, bottom = LauWellTheme.spacing.panel),
                horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.xs),
            ) {
                group.metrics.forEach { metric ->
                    SelectChip(metric.label, metric.id in selected, { onToggle(metric.id) }, group.category)
                }
            }
        }
    }
}

/** A small uppercase label over a block ("FREQUENT", "4 MATCHES"). */
@Composable
internal fun SmallLabel(text: String) {
    BasicText(text.uppercase(), style = LauWellTheme.typography.label.copy(color = LauWellTheme.colors.ink2, letterSpacing = 1.5.sp))
}
