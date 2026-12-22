package com.buildplan.preview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.buildplan.preview.presentation.LookPalette
import com.buildplan.preview.scene.SemanticGroup

/** What one look does to the same small house: its paper, its surfaces and its line. */
private class Ink(
    val above: Color, val below: Color, val ground: Color?,
    val front: Color, val side: Color, val roof: Color, val glass: Color, val door: Color,
    val line: Color? = null, val lineWidth: Float = 0f,
    val through: Boolean = false, val sheet: Boolean = false, val sun: Boolean = false, val shadow: Float = 0f,
)

/** The renderer's own palettes where a look has one, so the picture cannot promise another house. */
private fun inkOf(look: HouseLook): Ink {
    fun of(group: SemanticGroup) = LookPalette.swatchOf(look.mode, group).let { Color(0xFF000000 or it.rgb.toLong()) }
    fun Color.shaded(by: Float) = lerp(this, Color.Black, by)
    return when (look) {
        HouseLook.MODEL -> Ink(Color(0xFF6D7883), Color(0xFF59636D), null, Color(0xFFE9E3D8), Color(0xFFB7B0A5), Color(0xFF71503F), Color(0xFF8FB4C9), Color(0xFF8A5C38))
        HouseLook.REALISTIC -> Ink(Color(0xFF8DB4D6), Color(0xFFD5E4EE), Color(0xFF7D8F58), of(SemanticGroup.WALL_MAIN), of(SemanticGroup.WALL_MAIN).shaded(0.24f),
            of(SemanticGroup.ROOF_MAIN), of(SemanticGroup.WINDOW_GLASS), of(SemanticGroup.DOOR), shadow = 0.28f)
        HouseLook.CINEMATIC -> Ink(Color(0xFF394A78), Color(0xFFF6A765), Color(0xFF34422F), Color(0xFFE2B791), Color(0xFF7D6470),
            Color(0xFF2A2831), Color(0xFFFFD98A), Color(0xFF5B3526), sun = true, shadow = 0.4f)
        HouseLook.CLAY -> Ink(Color(0xFFD9D6D0), Color(0xFFC6C2BB), null, Color(0xFFF1EEE8), Color(0xFFCDC9C2), Color(0xFFA9A59E), Color(0xFF7C7974), Color(0xFFB4B0A9),
            line = Color(0xFF6A6761), lineWidth = 0.5f, shadow = 0.2f)
        HouseLook.LINE -> Ink(Color(0xFFFBFBF9), Color(0xFFF4F4F1), null, Color(0xFFFCFCFA), Color(0xFFF3F3F0), Color(0xFFE2E2DE), Color(0xFFD3D7DA), Color(0xFFEDEDE9),
            line = Color(0xFF1C1F23), lineWidth = 1.1f)
        HouseLook.TECHNICAL -> Ink(Color(0xFF232A32), Color(0xFF1B2128), null, of(SemanticGroup.WALL_MAIN), of(SemanticGroup.WALL_MAIN).shaded(0.28f), of(SemanticGroup.ROOF_MAIN),
            of(SemanticGroup.WINDOW_GLASS), of(SemanticGroup.DOOR), line = Color(0xFFE1E8EF), lineWidth = 0.9f)
        HouseLook.XRAY -> Ink(Color(0xFF1C2833), Color(0xFF141C24), null, of(SemanticGroup.WALL_MAIN).copy(alpha = 0.13f), of(SemanticGroup.WALL_MAIN).copy(alpha = 0.08f),
            of(SemanticGroup.ROOF_MAIN).copy(alpha = 0.16f), of(SemanticGroup.WINDOW_GLASS).copy(alpha = 0.75f), of(SemanticGroup.DOOR).copy(alpha = 0.7f),
            line = Color(0xFFCFE0EE), lineWidth = 0.8f, through = true)
        HouseLook.BLUEPRINT -> Ink(Color(0xFF123B70), Color(0xFF0F3363), null, of(SemanticGroup.WALL_MAIN), of(SemanticGroup.WALL_SECONDARY), of(SemanticGroup.ROOF_MAIN),
            Color(0xFF2F68AB), of(SemanticGroup.DOOR), line = Color(0xFFDDEBFA), lineWidth = 0.9f, sheet = true)
    }
}

/** The same small house drawn the way each look draws the big one. Drawn once per size, still after that. */
@Composable
internal fun LookPicture(look: HouseLook, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(PICTURE_CORNER)).drawWithCache {
            val ink = inkOf(look)
            val house = TinyHouse(size.width / 72f, size.height / 50f)
            val paper = Brush.verticalGradient(listOf(ink.above, ink.below), endY = size.height * if (ink.ground != null) 0.74f else 1f)
            onDrawBehind {
                drawRect(paper)
                draw(house, ink)
            }
        },
    )
}

/** A gabled house seen from its corner, on a 72 × 50 sheet. */
private class TinyHouse(private val x: Float, private val y: Float) {
    val unit = minOf(x, y)
    fun at(px: Float, py: Float) = Offset(px * x, py * y)
    private fun shape(vararg p: Float) = Path().apply {
        for (i in p.indices step 2) at(p[i], p[i + 1]).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        close()
    }

    val ground = shape(0f, 37f, 72f, 35f, 72f, 50f, 0f, 50f)
    val shadow = shape(33f, 43f, 61f, 38.5f, 69f, 41.5f, 42f, 47f)
    val front = shape(13f, 41f, 13f, 25f, 23.5f, 12.5f, 34f, 25f, 34f, 43f)
    val side = shape(34f, 43f, 34f, 25f, 60f, 23f, 60f, 38.5f)
    val roof = shape(23.5f, 11.5f, 49.5f, 10.5f, 62f, 23.6f, 35.5f, 26f)
    /** The near slope's thickness over the gable. */
    val verge = shape(23.5f, 11.5f, 11f, 26f, 12.6f, 27f, 23.5f, 14.4f, 34.2f, 27f, 35.5f, 26f)
    val chimney = shape(45f, 6.5f, 49f, 6.4f, 49f, 14.6f, 45f, 14.8f)
    val door = shape(16.5f, 41.5f, 16.5f, 31.2f, 21f, 31.4f, 21f, 41.9f)
    val panes = listOf(
        shape(24.5f, 31.5f, 30.5f, 31.8f, 30.5f, 37.5f, 24.5f, 37f), shape(21.3f, 20.4f, 25.7f, 20.4f, 25.7f, 25.6f, 21.3f, 25.6f),
        shape(38f, 30.2f, 45f, 29.6f, 45f, 38.6f, 38f, 39.6f), shape(49.5f, 29.2f, 56f, 28.7f, 56f, 33.6f, 49.5f, 34.3f),
    )
    /** The far edges and the floor between the storeys, seen only through the walls. */
    val hidden = listOf(13f to 41f, 38f to 36.5f, 60f to 38.5f, 38f to 36.5f, 38f to 36.5f, 38f to 20f, 13f to 27.6f, 34f to 29f, 34f to 29f, 60f to 26f).map { at(it.first, it.second) }
}

private fun DrawScope.draw(house: TinyHouse, ink: Ink) {
    ink.ground?.let { drawPath(house.ground, it) }
    if (ink.sheet) for (i in 1..8) {
        val faint = Color.White.copy(alpha = 0.09f)
        drawLine(faint, house.at(i * 8f, 0f), house.at(i * 8f, 50f), house.unit * 0.5f)
        if (i < 7) drawLine(faint, house.at(0f, i * 8f), house.at(72f, i * 8f), house.unit * 0.5f)
    }
    if (ink.sun) {
        val sun = house.at(60f, 27f)
        drawCircle(Brush.radialGradient(listOf(Color(0xCCFFF0C2), Color.Transparent), sun, house.unit * 24f), house.unit * 24f, sun)
        drawCircle(Color(0xFFFFF6DC), house.unit * 4f, sun)
    }
    if (ink.shadow > 0f) drawPath(house.shadow, Color.Black, alpha = ink.shadow)
    val line = Stroke(ink.lineWidth * house.unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun face(path: Path, fill: Color, inked: Boolean = true) {
        drawPath(path, fill)
        if (inked && ink.line != null) drawPath(path, ink.line, style = line)
    }
    if (ink.through) for (i in house.hidden.indices step 2) drawLine(ink.line ?: Color.White, house.hidden[i], house.hidden[i + 1], line.width * 0.7f, alpha = 0.5f)
    face(house.side, ink.side)
    face(house.front, ink.front)
    face(house.door, ink.door)
    for (pane in house.panes) face(pane, ink.glass)
    face(house.chimney, if (ink.through) ink.roof else ink.side)
    face(house.roof, ink.roof)
    if (!ink.through) face(house.verge, lerp(ink.roof, Color.White, 0.12f))
}
