package com.buildplan.preview.ui.edit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.buildplan.preview.ui.ShellIcons
import com.buildplan.preview.ui.glassAccent
import com.buildplan.preview.ui.glassInk

/**
 * One small drawing on a 48 × 36 field in the icons' own line: [solid] is the thing itself, [faint] the wall or the roof
 * it stands on, [glass] what is seen through.
 */
internal class EditDrawing(solid: String, faint: String = "", glass: String = "") {
    val solid: Path by lazy { path(solid) }
    val faint: Path by lazy { path(faint) }
    val glass: Path by lazy { path(glass) }

    private fun path(d: String) = if (d.isEmpty()) Path() else PathParser().parsePathString(d).toPath()
}

internal object EditDrawings {
    const val WIDTH = 48f
    const val HEIGHT = 36f
    private const val WALL = "M5 5H43V31H5Z"
    private const val ROOF = "M3 30L14 7H45L34 30Z"
    private const val GROUND = "M4 31.5H44"
    private const val HOUSE = "M8 16V31H42V16M29 16V31M5 16L13 6H36L45 16Z"
    private const val PANE = "M12 7H36V29H12Z"

    private val additions: Map<String, EditDrawing> by lazy { mapOf(
        "WALL" to EditDrawing("M7 13L35 6V26L7 33ZM35 6L41 9V29L35 26M7 13L13 16L41 9M13 16V31.5", ""),
        "SCREEN" to EditDrawing("M12 12L33 6.5V24.5L12 30ZM33 6.5L37 8.5V26.5L33 24.5M12 12L16 14L37 8.5M16 14V29", "M5 31H43"),
        "PARTITION" to EditDrawing("M5 14.5H25V18.5H5M35 14.5V18.5H43M35 14.5H43M35 18.5V28.5", "M5 6H43V30H5ZM35 28.5A10 10 0 0 1 25 18.5"),
        "WINDOW" to EditDrawing("M15 10H33V23H15ZM24 10V23M13 26H35", WALL, "M15 10H33V23H15Z"),
        "BALCONY_DOOR" to EditDrawing("M14 9H34V31H14ZM24 9V31M27 19V22", WALL, "M14 9H34V31H14Z"),
        "DOOR" to EditDrawing("M17 9H31V31H17ZM28 20V22M20.5 12.5H27.5V17H20.5Z", WALL),
        "GARAGE_DOOR" to EditDrawing("M9 12H39V31H9ZM9 16.8H39M9 21.5H39M9 26.3H39", WALL),
        "PASSAGE" to EditDrawing("M17 31V9H31V31M20.5 24H27.5M25 21.5L27.5 24L25 26.5", WALL),
        "ROOFLIGHT" to EditDrawing("M15.5 23L20.5 13H33L28 23ZM18 18H30.5", ROOF, "M15.5 23L20.5 13H33L28 23Z"),
        "DORMER" to EditDrawing("M13 28V17.5L21 10.5L29 17.5V28ZM17.5 28V20H24.5V28M21 10.5H33L39.5 17.5H29M39.5 17.5L34 28H29", ROOF, "M17.5 28V20H24.5V28Z"),
        "CHIMNEY" to EditDrawing("M27.5 15.5V7.5H36V24L27.5 15.5ZM25.5 4.5H38V7.5H25.5Z", "M4 31L24 11L44 31"),
        "BALCONY" to EditDrawing("M9 22H39V25.5H9ZM10.5 22V13H37.5V22M16 13V22M21.4 13V22M26.8 13V22M32.2 13V22", WALL),
        "TERRACE" to EditDrawing("M13 17H44L35 31H4ZM10 21.7H41M7 26.4H38", "M13 17V5H44V17"),
        "PLATFORM" to EditDrawing("M6 19L22 12L42 19L26 26.5ZM6 19V24.5L26 32V26.5M42 19V24.5L26 32"),
        "STEPS" to EditDrawing("M7 31V25H17V18.5H27V12H41V31Z", "M41 12V4"),
        "RAILING" to EditDrawing("M5 11H43M5 27H43M8 11V31M14.4 11V27M20.8 11V27M27.2 11V27M33.6 11V27M40 11V31", GROUND),
        "COLUMN" to EditDrawing("M20 9V31M28 9V31M17 5H31V9H17Z", GROUND),
        "BEAM" to EditDrawing("M5 12L37 7V13.5L5 18.5ZM37 7L42 9V15.5L37 13.5", "M10 18V31.5M37 13.5V31.5$GROUND"),
        "PERGOLA" to EditDrawing("M4 13H44V16H4ZM9 16V31M39 16V31M12 13V9M18 13V9M24 13V9M30 13V9M36 13V9", GROUND),
        "TIMBER_FRAME" to EditDrawing("M8 31V15L24 5L40 15V31M8 15H40M24 5V15M8 23L16 15M40 23L32 15", GROUND),
        "CANOPY" to EditDrawing("M9 11L38 16V18.5L9 13.5ZM9 26L31 17.3", "M9 4V32M14 32V19H24V32"),
        "ROOF" to EditDrawing("M4 23L14 8L24 23ZM14 8H36L45 23H24", "M7 23V31H21V23M21 31H42V23"),
        "FACADE_ZONE" to EditDrawing("M19 5H34V31H19ZM24 5V31M29 5V31", WALL),
        "ROOM" to EditDrawing("M7 6H41V30H27M7 6V30H17M17 30V20A10 10 0 0 1 27 30"),
    ) }

    private val options: Map<String, EditDrawing> by lazy { mapOf(
        "joint.FREE" to EditDrawing("M18 31L25 9H30.5L23.5 31Z", GROUND),
        "joint.ROOF" to EditDrawing("M30 18L35 20.5L41 31H35.5L31.5 23.5L28 21Z", "M4 5L30 18L28 21L4 9ZM8 11.5V31M4 31.5H44"),
        "joint.FRAME" to EditDrawing("M4 31V16L18 5L34 17.5L42 31H36.5L30.5 19.5L18 10L8.5 18V31Z", GROUND),
        "joint.WALL" to EditDrawing("M31 31V9H36V31ZM13 12H31V16H13Z", "M5 4H13V31H5ZM4 31.5H44"),
        "joint.BEAM" to EditDrawing("M21 12H27V31H21Z", "M4 6.5H44V12H4ZM4 31.5H44"),
        "joint.SLAB" to EditDrawing("M17 14H22.5V31H17Z", "M4 10L14 4H44L34 10ZM4 10V14H34V10M34 14L44 8V4M4 31.5H44"),
        "legs.BOTH" to EditDrawing("M5 31V15L24 4L43 15V31H38V18L24 9.5L10 18V31Z", GROUND),
        "legs.LEFT" to EditDrawing("M5 31V15L24 4L43 15V21L24 9.5L10 18V31Z", GROUND),
        "legs.RIGHT" to EditDrawing("M43 31V15L24 4L5 15V21L24 9.5L38 18V31Z", GROUND),
        "legs.NONE" to EditDrawing("M5 15L24 4L43 15V21L24 9.5L5 21Z", GROUND),
        "module.WINDOW_FIXED" to EditDrawing(PANE, "M17 23L25 12M23 24L31 13", PANE),
        "module.WINDOW_SASH" to EditDrawing("$PANE M24 7V29M21 17V20", "M12 7L24 18L12 29M36 7L24 18L36 29", PANE),
        "module.BALCONY_DOOR" to EditDrawing("M13 4H35V32H13ZM24 4V32M27 17V20.5", GROUND, "M13 4H35V32H13Z"),
        "module.SLIDING_HS" to EditDrawing("M5 6H43V31H5ZM24 6V31M10 19H19M15.5 15.5L19 19L15.5 22.5", GROUND, "M5 6H43V31H5Z"),
        "module.ENTRANCE_DOOR" to EditDrawing("M15 4H33V32H15ZM30 17V21M19 8H26V14H19ZM19 18H26V27H19Z", GROUND),
        "module.INTERIOR_DOOR" to EditDrawing("M16 5H32V32H16ZM29 18V21", GROUND),
        "module.GARAGE_SECTIONAL" to EditDrawing("M6 8H42V31H6ZM6 13.8H42M6 19.5H42M6 25.3H42", GROUND),
        "module.ROOFLIGHT" to EditDrawing("M13 24L20 11H35L28 24ZM16.5 17.5H31.5", ROOF, "M13 24L20 11H35L28 24Z"),
        "openSide.LEFT" to EditDrawing("M14 31V6L25 9V34L14 31ZM22 20V22", "M14 6H34V31H14"),
        "openSide.RIGHT" to EditDrawing("M34 31V6L23 9V34L34 31ZM26 20V22", "M34 6H14V31H34"),
        "headShape.FLAT" to EditDrawing("M11 8H37V29H11Z", "", "M11 8H37V29H11Z"),
        "headShape.RAKED" to EditDrawing("M11 17L37 6V29H11Z", "", "M11 17L37 6V29H11Z"),
        "headShape.TRIANGLE" to EditDrawing("M8 29L24 6L40 29Z", "", "M8 29L24 6L40 29Z"),
        "windowShape.RECTANGLE" to EditDrawing("M11 8H37V29H11Z", "", "M11 8H37V29H11Z"),
        "windowShape.TRIANGLE" to EditDrawing("M8 29L24 6L40 29Z", "", "M8 29L24 6L40 29Z"),
        "windowShape.TRIANGLE_LEFT" to EditDrawing("M10 29V6L39 29Z", "", "M10 29V6L39 29Z"),
        "windowShape.TRIANGLE_RIGHT" to EditDrawing("M38 29V6L9 29Z", "", "M38 29V6L9 29Z"),
        "windowShape.TRAPEZOID" to EditDrawing("M7 29L16 7H32L41 29Z", "", "M7 29L16 7H32L41 29Z"),
        "windowShape.HOUSE" to EditDrawing("M10 30V15L24 5L38 15V30Z", "", "M10 30V15L24 5L38 15V30Z"),
        "windowShape.OCTAGON" to EditDrawing("M18.5 5H29.5L37 12.5V23.5L29.5 31H18.5L11 23.5V12.5Z", "", "M18.5 5H29.5L37 12.5V23.5L29.5 31H18.5L11 23.5V12.5Z"),
        "windowShape.FREE" to EditDrawing("M9 27L15 8L36 5L40 24L26 31Z", "M9 27H9.1M15 8H15.1M36 5H36.1M40 24H40.1M26 31H26.1", "M9 27L15 8L36 5L40 24L26 31Z"),
        "front.PLAIN" to EditDrawing("M9 31V15L24 5L39 15V31Z", GROUND),
        "front.FRAME" to EditDrawing("M6 31V14L24 3L42 14V31H36V17L24 9.5L12 17V31Z", GROUND),
        "front.DEEP_FRAME" to EditDrawing("M5 31V14L24 3L43 14V31H38V17L24 8L10 17V31Z", "M10 31L16 28V19L24 13.5L32 19V28L38 31M16 28H32M10 17L16 19M38 17L32 19$GROUND"),
        "front.RAKES" to EditDrawing("M4 17L24 3L44 17V23L24 9L4 23Z", "M9 20V31M39 20V31$GROUND"),
        "front.PORTAL" to EditDrawing("M6 17H42V31H37.5V21.5H10.5V31H6Z", "M10 17V12L24 4L38 12V17$GROUND"),
        "front.PILLARS" to EditDrawing("M5 17H43V20.5H5ZM8 20.5H10.5V31H8ZM22.7 20.5H25.3V31H22.7ZM37.5 20.5H40V31H37.5Z", "M10 17V12L24 4L38 12V17$GROUND"),
        "eaves.FLUSH" to EditDrawing("M11 18L24 7L37 18Z", "M11 18V31M37 18V31$GROUND"),
        "eaves.OPEN" to EditDrawing("M7 21L24 7L41 21Z", "M12 21V31M36 21V31$GROUND"),
        "eaves.SOFFIT" to EditDrawing("M3 22L24 5L45 22V25H3Z", "M13 25V31M35 25V31M6 25V22.5M9 25V21M39 25V21M42 25V22.5$GROUND"),
        "roofShape.GABLE" to EditDrawing("M4 20L14 7L24 20ZM14 7H35L44 20H24", "M7 20V31H41V20M21 31V20"),
        "roofShape.SHED" to EditDrawing("M4 19L10 8H44L42 19Z", "M7 19V31H41V19"),
        "roofShape.FLAT" to EditDrawing("M4 13H44V17H4Z", "M7 17V31H41V17"),
        "roofShape.HIP" to EditDrawing("M4 20L15 8H33L44 20ZM15 8L20 20M33 8L28 20", "M7 20V31H41V20"),
        "section.SQUARE" to EditDrawing("M14 8H34V28H14Z"),
        "section.ROUND" to EditDrawing("M24 7A11 11 0 1 1 23.99 7Z"),
        "railing.NONE" to EditDrawing("M5 25H43V29H5Z", "M8 25V11H40V25"),
        "railing.GLASS" to EditDrawing("M5 27H43V30H5ZM8 27V10H40V27M24 10V27", "M12 23L20 13M29 23L36 14", "M8 10H40V27H8Z"),
        "railing.BARS" to EditDrawing("M5 27H43V30H5ZM8 27V10H40V27M13.3 10V27M18.7 10V27M24 10V27M29.3 10V27M34.7 10V27"),
        "boardDirection.ALONG_X" to EditDrawing("M5 11H43V31H5ZM5 16H43M5 21H43M5 26H43", "M5 11V4H43V11"),
        "boardDirection.ALONG_Z" to EditDrawing("M5 11H43V31H5ZM12.6 11V31M20.2 11V31M27.8 11V31M35.4 11V31", "M5 11V4H43V11"),
        "operation.FIXED" to EditDrawing(PANE, "M17 23L25 12M23 24L31 13", PANE),
        "operation.TURN" to EditDrawing("$PANE M36 7L12 18L36 29", "", PANE),
        "operation.TILT" to EditDrawing("$PANE M12 29L24 7L36 29", "", PANE),
        "operation.TURN_TILT" to EditDrawing("$PANE M36 7L12 18L36 29", "M12 29L24 7L36 29", PANE),
        "operation.SLIDING" to EditDrawing("$PANE M17 18H31M27.5 14.5L31 18L27.5 21.5", "", PANE),
        "operation.CENTRE_PIVOT" to EditDrawing("$PANE M12 18H36M20 14.5L24 11L28 14.5M20 21.5L24 25L28 21.5", "", PANE),
        "operation.TOP_HUNG" to EditDrawing("$PANE M12 7L24 29L36 7", "", PANE),
        "scope.THIS" to EditDrawing("M8 16H19V31H8Z", "$HOUSE M19 16V31", "M8 16H19V31H8Z"),
        "scope.FACADE" to EditDrawing("M8 16H29V31H8Z", HOUSE, "M8 16H29V31H8Z"),
        "scope.HOUSE" to EditDrawing("M8 16H29V31H8ZM29 16H42V31H29", HOUSE, "M8 16H42V31H8Z"),
        "scope.PLANE" to EditDrawing("M8 16H19V31H8Z", "$HOUSE M19 16V31", "M8 16H19V31H8Z"),
        "scope.SIDE" to EditDrawing("M8 16H29V31H8Z", HOUSE, "M8 16H29V31H8Z"),
        "scope.ALL" to EditDrawing("M8 16H29V31H8ZM29 16H42V31H29", HOUSE, "M8 16H42V31H8Z"),
        "zoneShape.RECT" to EditDrawing("M14 11H34V25H14Z", "M6 5H42V31H6Z", "M14 11H34V25H14Z"),
        "zoneShape.BAND" to EditDrawing("M6 20H42V31H6Z", "M6 5H42V31H6Z", "M6 20H42V31H6Z"),
        "zoneShape.COLUMN" to EditDrawing("M18 5H30V31H18Z", "M6 5H42V31H6Z", "M18 5H30V31H18Z"),
        "zoneShape.ARCH" to EditDrawing("M15 31V17C15 11 19 8.5 24 8.5S33 11 33 17V31Z", "M6 5H42V31H6Z", "M15 31V17C15 11 19 8.5 24 8.5S33 11 33 17V31Z"),
        "zoneShape.TRIANGLE" to EditDrawing("M12 27L24 9L36 27Z", "M6 5H42V31H6Z", "M12 27L24 9L36 27Z"),
        "zoneShape.SLANT" to EditDrawing("M12 27V20L36 9V27Z", "M6 5H42V31H6Z", "M12 27V20L36 9V27Z"),
        "zoneShape.OVAL" to EditDrawing("M24 9C31 9 36 13 36 18S31 27 24 27S12 23 12 18S17 9 24 9Z", "M6 5H42V31H6Z", "M24 9C31 9 36 13 36 18S31 27 24 27S12 23 12 18S17 9 24 9Z"),
    ) }

    fun addition(code: String): EditDrawing? = additions[code]
    fun option(param: String, code: String): EditDrawing? = options["$param.${code.substringBefore(':')}"]
    val drawnAdditions: Set<String> get() = additions.keys
    val drawnOptions: Set<String> get() = options.keys
}

@Composable
internal fun EditDrawingView(d: EditDrawing, modifier: Modifier = Modifier) {
    val ink = glassInk()
    val accent = glassAccent()
    Canvas(modifier.aspectRatio(EditDrawings.WIDTH / EditDrawings.HEIGHT)) {
        val k = size.width / EditDrawings.WIDTH
        scale(k, k, Offset.Zero) {
            val line = Stroke(1.6.dp.toPx() / k, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(d.glass, accent, alpha = 0.2f)
            drawPath(d.faint, ink, alpha = 0.34f, style = line)
            drawPath(d.solid, ink, style = line)
        }
    }
}

/** What a wall, a roof or a deck is made of: a scrap of it, in the colour it has now. */
@Composable
internal fun FinishScrap(code: String, colour: Color?, modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(EditDrawings.WIDTH / EditDrawings.HEIGHT).clip(RoundedCornerShape(10.dp))) { drawFinish(code, colour ?: ownColour(code)) }
}

/** What a material is like when nobody has painted it. */
private fun ownColour(code: String): Color = when (code) {
    "TIMBER_VERTICAL", "TIMBER_HORIZONTAL", "DECK_BOARDS" -> Color(0xFFB98650)
    "BRICK" -> Color(0xFFA5563C)
    "STONE", "PAVING" -> Color(0xFFA9A49A)
    "CONCRETE" -> Color(0xFFB4B4B0)
    "TILE_FLAT", "TILE_PROFILED" -> Color(0xFF4A4D50)
    "STANDING_SEAM", "METAL" -> Color(0xFF5A6166)
    "MEMBRANE" -> Color(0xFF3C3F42)
    else -> Color(0xFFE9E5DB)
}

private fun DrawScope.drawFinish(code: String, base: Color) {
    drawRect(base)
    val dark = lerp(base, Color.Black, if (base.luminance() < 0.08f) 0.55f else 0.3f)
    val light = lerp(base, Color.White, if (base.luminance() < 0.08f) 0.2f else 0.28f)
    val w = size.width
    val h = size.height
    val thin = 1.dp.toPx()
    fun h(y: Float, c: Color = dark, t: Float = thin, from: Float = 0f, to: Float = w) = drawLine(c, Offset(from, y), Offset(to, y), t)
    fun v(x: Float, c: Color = dark, t: Float = thin, from: Float = 0f, to: Float = h) = drawLine(c, Offset(x, from), Offset(x, to), t)
    when (code) {
        "TIMBER_VERTICAL" -> for (i in 1..6) { v(w * i / 7); v(w * i / 7 + thin, light.copy(alpha = 0.5f)); v(w * (i - 0.45f) / 7, dark.copy(alpha = 0.25f), thin * 0.6f, h * 0.1f * (i % 3), h * (0.6f + 0.13f * (i % 3))) }
        "TIMBER_HORIZONTAL", "DECK_BOARDS" -> {
            val n = if (code == "DECK_BOARDS") 5 else 6
            for (i in 1 until n) { h(h * i / n); h(h * i / n + thin, light.copy(alpha = 0.5f)); h(h * (i - 0.45f) / n, dark.copy(alpha = 0.25f), thin * 0.6f, w * 0.12f * (i % 3), w * (0.55f + 0.14f * (i % 3))) }
            if (code == "DECK_BOARDS") for (i in 0 until n) v(w * (if (i % 2 == 0) 0.34f else 0.72f), dark, thin, h * i / n, h * (i + 1) / n)
        }
        "BRICK" -> for (r in 0 until 5) {
            h(h * r / 5, light, thin * 1.2f)
            for (i in 0..4) v(w * (i + if (r % 2 == 0) 0f else 0.5f) / 4, light, thin * 1.2f, h * r / 5, h * (r + 1) / 5)
        }
        "STONE" -> {
            h(h * 0.32f, dark); h(h * 0.66f, dark)
            v(w * 0.36f, dark, thin, 0f, h * 0.32f); v(w * 0.78f, dark, thin, 0f, h * 0.32f)
            v(w * 0.2f, dark, thin, h * 0.32f, h * 0.66f); v(w * 0.58f, dark, thin, h * 0.32f, h * 0.66f)
            v(w * 0.42f, dark, thin, h * 0.66f, h); v(w * 0.74f, dark, thin, h * 0.66f, h)
        }
        "PAVING" -> { for (i in 1..2) h(h * i / 3); for (i in 1..3) v(w * i / 4) }
        "CONCRETE" -> for (i in SPECKS.indices step 2) drawCircle(if (i % 4 == 0) dark.copy(alpha = 0.5f) else light, thin * (0.7f + i % 3 * 0.35f), Offset(w * SPECKS[i], h * SPECKS[i + 1]))
        "TILE_FLAT" -> for (r in 0 until 4) {
            h(h * (r + 1) / 4, dark, thin * 1.6f)
            for (i in 0..4) v(w * (i + if (r % 2 == 0) 0f else 0.5f) / 4, dark, thin, h * r / 4, h * (r + 1) / 4)
        }
        "TILE_PROFILED" -> for (r in 0 until 3) for (i in 0 until 5) {
            val a = Offset(w * i / 5, h * r / 3)
            drawArc(dark, 0f, 180f, false, a + Offset(0f, h / 3 - w / 10), Size(w / 5, w / 5), style = Stroke(thin * 1.4f))
            v(a.x + w / 5, light.copy(alpha = 0.6f), thin, a.y, a.y + h / 3)
        }
        "STANDING_SEAM", "METAL" -> for (i in 1..4) { v(w * i / 5, dark, thin * 1.4f); v(w * i / 5 + thin * 1.4f, light, thin) }
        "MEMBRANE" -> { v(w * 0.5f, light.copy(alpha = 0.5f), thin); for (i in SPECKS.indices step 2) drawCircle(light.copy(alpha = 0.5f), thin * 0.5f, Offset(w * SPECKS[i], h * SPECKS[i + 1])) }
        else -> for (i in SPECKS.indices step 2) drawCircle(dark.copy(alpha = 0.22f), thin * 0.7f, Offset(w * SPECKS[i], h * SPECKS[i + 1]))
    }
}

/** Grains of plaster and concrete, in shares of the scrap. */
private val SPECKS = floatArrayOf(.08f, .2f, .2f, .62f, .16f, .88f, .3f, .3f, .38f, .74f, .44f, .14f, .52f, .5f, .6f, .84f, .66f, .26f, .74f, .62f, .82f, .1f, .88f, .8f, .94f, .42f, .05f, .5f, .56f, .3f, .72f, .9f)

internal object EditIcons {
    val undo: ImageVector by lazy { ShellIcons.outline("EditUndo") { moveTo(8.5f, 5f); lineTo(4.5f, 9f); lineTo(8.5f, 13f); moveTo(4.5f, 9f); lineTo(14f, 9f); curveTo(17.3f, 9f, 19.5f, 11.2f, 19.5f, 14f); curveTo(19.5f, 16.8f, 17.3f, 19f, 14f, 19f); lineTo(9f, 19f) } }
    val redo: ImageVector by lazy { ShellIcons.outline("EditRedo") { moveTo(15.5f, 5f); lineTo(19.5f, 9f); lineTo(15.5f, 13f); moveTo(19.5f, 9f); lineTo(10f, 9f); curveTo(6.7f, 9f, 4.5f, 11.2f, 4.5f, 14f); curveTo(4.5f, 16.8f, 6.7f, 19f, 10f, 19f); lineTo(15f, 19f) } }
    val plus: ImageVector by lazy { ShellIcons.outline("EditPlus") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) } }
    val minus: ImageVector by lazy { ShellIcons.outline("EditMinus") { moveTo(5f, 12f); lineTo(19f, 12f) } }
    /** A wall and a part of it set off. */
    val part: ImageVector by lazy { ShellIcons.outline("EditPart") { moveTo(3.5f, 5f); lineTo(20.5f, 5f); lineTo(20.5f, 19f); lineTo(3.5f, 19f); close(); moveTo(8.5f, 19f); lineTo(8.5f, 12.5f); curveTo(8.5f, 8f, 15.5f, 8f, 15.5f, 12.5f); lineTo(15.5f, 19f) } }
    /** Two pieces of a wall and the cut between them. */
    val split: ImageVector by lazy { ShellIcons.outline("EditSplit") { moveTo(3.5f, 8f); lineTo(9f, 8f); lineTo(9f, 16f); lineTo(3.5f, 16f); moveTo(20.5f, 8f); lineTo(15f, 8f); lineTo(15f, 16f); lineTo(20.5f, 16f); moveTo(12f, 3.5f); lineTo(12f, 6.5f); moveTo(12f, 10.5f); lineTo(12f, 13.5f); moveTo(12f, 17.5f); lineTo(12f, 20.5f) } }
    val mirror: ImageVector by lazy { ShellIcons.outline("EditMirror") { moveTo(9f, 6f); lineTo(9f, 18f); lineTo(3f, 18f); close(); moveTo(15f, 6f); lineTo(15f, 18f); lineTo(21f, 18f); close(); moveTo(12f, 3.5f); lineTo(12f, 20.5f) } }
    /** Two that mirror each other, tied. */
    val twin: ImageVector by lazy { ShellIcons.outline("EditTwin") { moveTo(3f, 7f); lineTo(8.5f, 7f); lineTo(8.5f, 17f); lineTo(3f, 17f); close(); moveTo(15.5f, 7f); lineTo(21f, 7f); lineTo(21f, 17f); lineTo(15.5f, 17f); close(); moveTo(12f, 3.5f); lineTo(12f, 6f); moveTo(12f, 9f); lineTo(12f, 11f); moveTo(12f, 13f); lineTo(12f, 15f); moveTo(12f, 18f); lineTo(12f, 20.5f) } }
    val pencil: ImageVector by lazy { ShellIcons.outline("EditPencil") { moveTo(4.5f, 19.5f); lineTo(5.5f, 15f); lineTo(16f, 4.5f); lineTo(19.5f, 8f); lineTo(9f, 18.5f); close(); moveTo(13.5f, 7f); lineTo(17f, 10.5f) } }
    /** A paint roller. */
    val roller: ImageVector by lazy { ShellIcons.outline("EditRoller") { moveTo(4.5f, 4f); lineTo(17f, 4f); lineTo(17f, 9.5f); lineTo(4.5f, 9.5f); close(); moveTo(17f, 6.7f); lineTo(20f, 6.7f); lineTo(20f, 12.5f); lineTo(12f, 12.5f); lineTo(12f, 15f); moveTo(10.4f, 15f); lineTo(13.6f, 15f); lineTo(13.6f, 21f); lineTo(10.4f, 21f); close() } }
    private fun androidx.compose.ui.graphics.vector.PathBuilder.horseshoe() {
        moveTo(5f, 4f); lineTo(9.5f, 4f); lineTo(9.5f, 12f)
        curveTo(9.5f, 15.4f, 14.5f, 15.4f, 14.5f, 12f)
        lineTo(14.5f, 4f); lineTo(19f, 4f); lineTo(19f, 12f)
        curveTo(19f, 22f, 5f, 22f, 5f, 12f); close()
        moveTo(5f, 8f); lineTo(9.5f, 8f); moveTo(14.5f, 8f); lineTo(19f, 8f)
    }
    val magnet: ImageVector by lazy { ShellIcons.outline("EditMagnet") { horseshoe() } }
    val magnetOff: ImageVector by lazy { ShellIcons.outline("EditMagnetOff") { horseshoe(); moveTo(3f, 3.5f); lineTo(21f, 21f) } }
    /** Two arrows from one foot: along a slope and square to it. */
    val gizmoLocal: ImageVector by lazy { ShellIcons.outline("EditGizmoLocal") { moveTo(8f, 18.5f); lineTo(20f, 11.6f); moveTo(15.8f, 11.2f); lineTo(20f, 11.6f); lineTo(18.2f, 15.4f); moveTo(8f, 18.5f); lineTo(2.9f, 9.6f); moveTo(2.6f, 13.6f); lineTo(2.9f, 9.6f); lineTo(6.7f, 11.2f) } }
    /** The same, level and plumb. */
    val gizmoWorld: ImageVector by lazy { ShellIcons.outline("EditGizmoWorld") { moveTo(5.5f, 18.5f); lineTo(20f, 18.5f); moveTo(16.8f, 15.4f); lineTo(20f, 18.5f); lineTo(16.8f, 21.6f); moveTo(5.5f, 18.5f); lineTo(5.5f, 4f); moveTo(2.4f, 7.2f); lineTo(5.5f, 4f); lineTo(8.6f, 7.2f) } }
    /** Four ways to go. */
    val move: ImageVector by lazy { ShellIcons.outline("EditMove") {
        moveTo(12f, 3f); lineTo(12f, 21f); moveTo(3f, 12f); lineTo(21f, 12f)
        moveTo(9.4f, 5.6f); lineTo(12f, 3f); lineTo(14.6f, 5.6f); moveTo(9.4f, 18.4f); lineTo(12f, 21f); lineTo(14.6f, 18.4f)
        moveTo(5.6f, 9.4f); lineTo(3f, 12f); lineTo(5.6f, 14.6f); moveTo(18.4f, 9.4f); lineTo(21f, 12f); lineTo(18.4f, 14.6f)
    } }
    /** A small box pulled out to a large one. */
    val size: ImageVector by lazy { ShellIcons.outline("EditSize") {
        moveTo(4f, 13f); lineTo(11f, 13f); lineTo(11f, 20f); lineTo(4f, 20f); close()
        moveTo(4f, 9f); lineTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(15f, 20f)
        moveTo(11f, 13f); lineTo(16.5f, 7.5f); moveTo(12.6f, 7.5f); lineTo(16.5f, 7.5f); lineTo(16.5f, 11.4f)
    } }
    /** A bent outline with a dot on each of its corners. */
    val corners: ImageVector by lazy { ShellIcons.outline("EditCorners") {
        moveTo(6f, 16.4f); lineTo(6f, 9.6f); moveTo(8f, 7.2f); lineTo(16f, 5.6f); moveTo(18f, 7.2f); lineTo(18f, 16.4f); moveTo(16f, 18.4f); lineTo(8f, 18.4f)
        for ((x, y) in listOf(6f to 7.6f, 18f to 5.2f, 18f to 18.4f, 6f to 18.4f)) { moveTo(x - 1.9f, y); curveTo(x - 1.9f, y - 2.5f, x + 1.9f, y - 2.5f, x + 1.9f, y); curveTo(x + 1.9f, y + 2.5f, x - 1.9f, y + 2.5f, x - 1.9f, y) }
    } }
    /** Round, most of the way, with a head. */
    val turn: ImageVector by lazy { ShellIcons.outline("EditTurn") {
        moveTo(19.4f, 9.3f); curveTo(18.2f, 6.1f, 15.4f, 4.1f, 12f, 4.1f); curveTo(7.6f, 4.1f, 4.1f, 7.6f, 4.1f, 12f)
        curveTo(4.1f, 16.4f, 7.6f, 19.9f, 12f, 19.9f); curveTo(15.7f, 19.9f, 18.7f, 17.5f, 19.6f, 14.2f)
        moveTo(20.4f, 4.7f); lineTo(19.6f, 9.5f); lineTo(14.9f, 8.7f)
    } }
    val restore: ImageVector by lazy { ShellIcons.outline("EditRestore") { moveTo(4.5f, 4.5f); lineTo(4.5f, 9.5f); lineTo(9.5f, 9.5f); moveTo(4.5f, 9.5f); curveTo(6f, 6.5f, 8.8f, 4.5f, 12f, 4.5f); curveTo(16.2f, 4.5f, 19.5f, 7.8f, 19.5f, 12f); curveTo(19.5f, 16.2f, 16.2f, 19.5f, 12f, 19.5f); curveTo(8.9f, 19.5f, 6.2f, 17.6f, 5.1f, 14.9f) } }
}
