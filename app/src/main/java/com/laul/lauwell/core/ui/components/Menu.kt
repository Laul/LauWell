package com.laul.lauwell.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.laul.lauwell.R
import com.laul.lauwell.core.ui.theme.LauWellTheme

/** A line of a [MenuAction]'s menu; [danger] draws it in the danger colour (Delete). */
data class MenuItem(
    val text: String,
    @DrawableRes val icon: Int,
    val danger: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * The header's "…" (a [IconAction] with more_horiz): opens a menu under it, end-aligned, styled as the dose menu
 * (surface, shadow, hairline). A line closes the menu, then runs its action.
 */
@Composable
fun MenuAction(contentDescription: String, items: List<MenuItem>, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        IconAction(R.drawable.ic_more_horiz, contentDescription, onClick = { open = true })
        if (open) {
            val gap = with(LocalDensity.current) { LauWellTheme.spacing.xxs.roundToPx() }
            Popup(
                popupPositionProvider = remember(gap) { BelowEnd(gap) },
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                Menu(items, onPicked = { open = false })
            }
        }
    }
}

@Composable
internal fun Menu(items: List<MenuItem>, onPicked: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LauWellTheme.colors
    val shape = LauWellTheme.shapes.headerAction
    Column(
        modifier
            .width(220.dp)
            .shadow(12.dp, shape)
            .clip(shape)
            .background(colors.surface)
            .border(LauWellTheme.strokes.hairline, colors.lineSoft, shape),
    ) {
        items.forEachIndexed { i, item ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(LauWellTheme.strokes.hairline).background(colors.lineSoft))
            val tint = if (item.danger) colors.danger else colors.ink
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(role = Role.Button) { onPicked(); item.onClick() }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LauWellTheme.spacing.sm),
            ) {
                LauWellIcon(item.icon, contentDescription = null, tint = tint, size = 20.dp)
                BasicText(item.text, style = LauWellTheme.typography.item.copy(color = tint, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/** Puts a popup under its anchor, end-aligned, [gap] px apart; above it when there is no room below. */
private class BelowEnd(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val below = anchorBounds.bottom + gap
        val y = if (below + popupContentSize.height <= windowSize.height) below else anchorBounds.top - gap - popupContentSize.height
        return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)), y.coerceAtLeast(0))
    }
}
