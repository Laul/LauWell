package com.laul.lauwell.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.laul.lauwell.R
import com.laul.lauwell.core.catalog.Category
import com.laul.lauwell.core.ui.theme.LauWellTheme

/**
 * What the medication is (design flow A v3, the Form picker): twelve choices, each with its icon. The form is also
 * the medication's icon in the card and the lists. Nothing finer is kept ("Tablet, chewable" is a Tablet, decision
 * of 2026-12-09).
 */
enum class MedicationForm(val label: String) {
    Tablet("Tablet"),
    Capsule("Capsule"),
    Softgel("Softgel"),
    Powder("Powder"),
    Liquid("Liquid"),
    Drops("Drops"),
    Injection("Injection"),
    Cream("Cream"),
    Inhaler("Inhaler"),
    Spray("Spray"),
    Patch("Patch"),
    Other("Other"),
    ;

    /** Stored on the medication (`pill_shape`): never rename an entry once shipped. */
    val key: String get() = name.lowercase()

    companion object {
        /** The form a stored key names; "oval", from the first add flow, is a tablet. Unknown: null (the default icon). */
        fun fromKey(key: String?): MedicationForm? = when (key) {
            null -> null
            "oval" -> Tablet
            else -> entries.firstOrNull { it.key == key }
        }

        /** The form whose label is [text] ("Capsule"), as the medication's `form` holds it; null when none is. */
        fun fromLabel(text: String?): MedicationForm? = entries.firstOrNull { it.label.equals(text?.trim(), ignoreCase = true) }
    }
}

/**
 * The colors a medication can be drawn in (design flow A v3, the Color row). These are the physical pill's colors,
 * not theme colors: the same in light and dark mode.
 */
enum class PillColor(val color: Color) {
    White(Color(0xFFFFFFFF)),
    Yellow(Color(0xFFF6D860)),
    Orange(Color(0xFFF2994A)),
    Pink(Color(0xFFF2A7C3)),
    Red(Color(0xFFE5604F)),
    Purple(Color(0xFF9B7AD1)),
    Blue(Color(0xFF5B9BE0)),
    Green(Color(0xFF6DBF7B)),
    Tan(Color(0xFFD9B98A)),
    ;

    /** Stored on the medication (`pill_color`): never rename an entry once shipped. */
    val key: String get() = name.lowercase()

    companion object {
        /** The color a stored key names; the first add flow's "cream" is tan, its "grey" white. Unknown: null. */
        fun fromKey(key: String?): PillColor? = when (key) {
            null -> null
            "cream" -> Tan
            "grey" -> White
            else -> entries.firstOrNull { it.key == key }
        }
    }
}

/** How a medication is drawn: its form, filled with its color. */
data class PillLook(val form: MedicationForm, val color: PillColor = PillColor.White)

/** The tile sizes: a list row, the add flow's card, the detail header, a large one. */
enum class PillTileSize(val tile: Dp, val corner: Dp, val glyph: Dp) {
    Row(40.dp, 10.dp, 28.dp),
    Card(44.dp, 10.dp, 32.dp),
    Detail(64.dp, 14.dp, 44.dp),
    Hero(72.dp, 16.dp, 52.dp),
}

/**
 * A medication's icon in a square, at the start of a list row, a detail header or the add flow's card: recessed
 * (`surface2`), or [tinted] in the Treatments tint with its edge as in the v3 card. With no [look], the medication
 * icon stands in.
 */
@Composable
fun PillTile(look: PillLook?, modifier: Modifier = Modifier, size: PillTileSize = PillTileSize.Row, tinted: Boolean = false) {
    val colors = LauWellTheme.colors
    val treatments = colors.forCategory(Category.Treatments)
    val shape = RoundedCornerShape(size.corner)
    Box(
        modifier
            .size(size.tile)
            .clip(shape)
            .then(
                if (tinted) {
                    Modifier.background(treatments.fg.copy(alpha = TintAlpha)).border(1.dp, treatments.fg.copy(alpha = EdgeAlpha), shape)
                } else {
                    Modifier.background(colors.surface2)
                },
            ),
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
 * The form's icon, drawn from the design's 28-unit paths: outlined in the Treatments color, its body filled with the
 * look's color ("Other" is three dots in the outline color).
 */
@Composable
fun PillGlyph(look: PillLook, modifier: Modifier = Modifier) {
    val outline = LauWellTheme.colors.forCategory(Category.Treatments).fg
    val parts = remember(look.form) { glyphParts(look.form) }
    Canvas(modifier) {
        val u = size.minDimension / 28f
        val stroke = Stroke(width = 1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(u, pivot = Offset.Zero) {
            rotate(parts.rotation, pivot = Offset(14f, 14f)) {
                parts.filled.forEach { path ->
                    drawPath(path, look.color.color)
                    drawPath(path, outline, style = stroke)
                }
                parts.lines.forEach { drawPath(it, outline, style = stroke) }
                parts.dots.forEach { drawPath(it, outline) }
            }
        }
    }
}

/** A glyph: [filled] bodies (filled, then outlined), [lines] only stroked, [dots] filled in the outline color. */
private class GlyphParts(
    val filled: List<Path>,
    val lines: List<Path> = emptyList(),
    val dots: List<Path> = emptyList(),
    val rotation: Float = 0f,
)

private fun path(d: String): Path = PathParser().parsePathString(d).toPath()

private fun circle(cx: Float, cy: Float, r: Float) = path("M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z")

private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) = path(
    "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}" +
        "h${-(w - 2 * r)}a$r $r 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a$r $r 0 0 1 $r ${-r}z",
)

/** The design's icons (flow A v3, Form picker), on its 28-unit grid. */
private fun glyphParts(form: MedicationForm): GlyphParts = when (form) {
    MedicationForm.Tablet -> GlyphParts(listOf(circle(14f, 14f, 9f)), listOf(path("M8.5 14h11")))
    MedicationForm.Capsule -> GlyphParts(listOf(rect(3f, 9f, 22f, 10f, 5f)), listOf(path("M14 9v10")), rotation = -45f)
    MedicationForm.Softgel -> GlyphParts(
        listOf(path("M4 14a10 6.5 0 1 0 20 0a10 6.5 0 1 0 -20 0z")),
        listOf(path("M7.5 13a5 5 0 0 1 4 -3")),
        rotation = -45f,
    )
    MedicationForm.Powder -> GlyphParts(
        listOf(path("M6 8h16v14a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 6 22z")),
        listOf(path("M6 8l2-3.5h12L22 8M10 15h8")),
    )
    MedicationForm.Liquid -> GlyphParts(listOf(rect(8f, 9f, 12f, 15f, 2.5f)), listOf(path("M11 9V5h6v4"), path("M8 15h12")))
    MedicationForm.Drops -> GlyphParts(listOf(path("M14 4c4.5 5.5 6.5 8.5 6.5 11.5a6.5 6.5 0 0 1-13 0C7.5 12.5 9.5 9.5 14 4z")))
    MedicationForm.Injection -> GlyphParts(
        listOf(rect(7f, 10.5f, 12f, 7f, 1.5f)),
        listOf(path("M19 14h5.5M7 14H3.5M7 9v10M12 10.5v7")),
        rotation = -45f,
    )
    MedicationForm.Cream -> GlyphParts(listOf(rect(5f, 13f, 18f, 10f, 3f), rect(6.5f, 7.5f, 15f, 5.5f, 1.8f)))
    MedicationForm.Inhaler -> GlyphParts(
        listOf(path("M8 6a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v10h6a1 1 0 0 1 1 1v3a1 1 0 0 1-1 1H10a2 2 0 0 1-2-2z")),
    )
    MedicationForm.Spray -> GlyphParts(listOf(rect(9f, 12f, 11f, 12f, 2.5f)), listOf(path("M12 12V8h5v4M11 5h6M20 7l3.5-1.5M20 10h3.5")))
    MedicationForm.Patch -> GlyphParts(listOf(rect(5f, 5f, 18f, 18f, 5.5f), rect(10f, 10f, 8f, 8f, 2f)))
    MedicationForm.Other -> GlyphParts(emptyList(), dots = listOf(circle(7f, 14f, 1.6f), circle(14f, 14f, 1.6f), circle(21f, 14f, 1.6f)))
}

private const val TintAlpha = 0.07f
private const val EdgeAlpha = 0.28f
