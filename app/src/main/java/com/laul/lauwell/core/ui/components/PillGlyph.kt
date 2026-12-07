package com.laul.lauwell.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.laul.lauwell.R
import com.laul.lauwell.core.ui.theme.LauWellTheme

/** The four pill shapes the add flow offers (design board 11, "What does it look like?"). */
enum class PillShape {
    Tablet, Oval, Capsule, Softgel;

    /** Stored on the medication (`pill_shape`): never rename an entry once shipped. */
    val key: String get() = name.lowercase()

    companion object {
        fun fromKey(key: String?): PillShape? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The colors a pill can be drawn in (design board 11). These are the physical pill's colors, not theme
 * colors: the same in light and dark mode.
 */
enum class PillColor(val color: Color) {
    White(Color(0xFFFFFFFF)),
    Cream(Color(0xFFF5E7A8)),
    Pink(Color(0xFFF6C6D4)),
    Blue(Color(0xFFCFE0F5)),
    Red(Color(0xFFC8553D)),
    Yellow(Color(0xFFF2B544)),
    Green(Color(0xFF9BD3A8)),
    Grey(Color(0xFF7A7F85)),
    ;

    /** Stored on the medication (`pill_color`): never rename an entry once shipped. */
    val key: String get() = name.lowercase()

    companion object {
        fun fromKey(key: String?): PillColor? = entries.firstOrNull { it.key == key }
    }
}

/** What a medication looks like, as the user described it. Optional: no look draws the medication icon. */
@Immutable
data class PillLook(val shape: PillShape, val color: PillColor)

/** The three tile sizes of the design: a list row, the detail header, the add flow's last step. */
enum class PillTileSize(val tile: Dp, val corner: Dp, val glyph: Dp) {
    Row(40.dp, 10.dp, 28.dp),
    Detail(64.dp, 14.dp, 44.dp),
    Hero(72.dp, 16.dp, 52.dp),
}

/**
 * A medication's pill drawn in a recessed square (`surface2`), at the start of a list row, a detail header
 * or the add flow. With no [look], the Material medication icon stands in.
 */
@Composable
fun PillTile(look: PillLook?, modifier: Modifier = Modifier, size: PillTileSize = PillTileSize.Row) {
    val colors = LauWellTheme.colors
    Box(
        modifier
            .size(size.tile)
            .clip(RoundedCornerShape(size.corner))
            .background(colors.surface2),
        contentAlignment = Alignment.Center,
    ) {
        if (look == null) {
            LauWellIcon(R.drawable.ic_medication, contentDescription = null, tint = colors.ink2, size = size.glyph * 0.8f)
        } else {
            PillGlyph(look, Modifier.size(size.glyph))
        }
    }
}

/**
 * The pill alone, drawn on a 28-unit grid as in the design: a scored tablet, a scored oval, a two-tone capsule,
 * a glossy softgel. Outlined in the dose `pending` grey, except the softgel, outlined in a darker shade of its own color.
 */
@Composable
fun PillGlyph(look: PillLook, modifier: Modifier = Modifier) {
    val outline = LauWellTheme.colors.dose.pending
    Canvas(modifier) {
        val u = size.minDimension / 28f
        val stroke = Stroke(width = 1.2f * u)
        val fill = look.color.color
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        when (look.shape) {
            PillShape.Tablet -> {
                drawCircle(fill, radius = 9 * u, center = p(14f, 14f))
                drawCircle(outline, radius = 9 * u, center = p(14f, 14f), style = stroke)
                drawLine(outline, p(8.5f, 14f), p(19.5f, 14f), strokeWidth = stroke.width)
            }
            PillShape.Oval -> {
                rotate(-30f, pivot = p(14f, 14f)) { ellipse(u, 10.5f, 6.5f, fill, outline, stroke) }
                drawLine(outline, p(9f, 17f), p(19f, 11f), strokeWidth = stroke.width)
            }
            PillShape.Capsule -> rotate(-35f, pivot = p(14f, 14f)) {
                val body = Rect(p(4.5f, 9f), p(23.5f, 19f))
                val corner = CornerRadius(5 * u)
                clipRect(left = body.left, top = body.top, right = 14 * u, bottom = body.bottom) {
                    drawRoundRect(fill, body.topLeft, body.size, corner)
                }
                clipRect(left = 14 * u, top = body.top, right = body.right, bottom = body.bottom) {
                    drawRoundRect(lerp(fill, Color.White, CapsuleLightHalf), body.topLeft, body.size, corner)
                }
                drawRoundRect(outline, body.topLeft, body.size, corner, style = stroke)
            }
            PillShape.Softgel -> {
                rotate(-30f, pivot = p(14f, 14f)) {
                    ellipse(u, 10f, 6.5f, fill, lerp(fill, Color.Black, SoftgelEdge), stroke)
                }
                val shine = Path().apply {
                    moveTo(9.5f * u, 12.5f * u)
                    cubicTo(11f * u, 10.5f * u, 13f * u, 9.5f * u, 15f * u, 9.5f * u)
                }
                drawPath(shine, Color.White, style = Stroke(width = 1.4f * u))
            }
        }
    }
}

/** An ellipse of radii [rx], [ry] centred on the grid's middle (14, 14), [u] px per grid unit. */
private fun DrawScope.ellipse(u: Float, rx: Float, ry: Float, fill: Color, outline: Color, stroke: Stroke) {
    val topLeft = Offset((14f - rx) * u, (14f - ry) * u)
    val size = Size(2 * rx * u, 2 * ry * u)
    drawOval(fill, topLeft, size)
    drawOval(outline, topLeft, size, style = stroke)
}

// The design's capsule pairs #C8553D with #E9B8A8, and its softgel #F2B544 with an edge of #C48A1C.
private const val CapsuleLightHalf = 0.6f
private const val SoftgelEdge = 0.2f
