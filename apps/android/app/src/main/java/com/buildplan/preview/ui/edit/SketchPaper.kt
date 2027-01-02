package com.buildplan.preview.ui.edit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.edit.DrawnLeaf
import com.buildplan.preview.edit.DrawnLevel
import com.buildplan.preview.edit.DrawnOpening
import com.buildplan.preview.edit.DrawnPoint
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.ui.MeasureFamily
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.PI
import kotlin.math.sin

/**
 * The open storey as an architect draws it (OWNER, 1444: "możliwość edycji domu także jako szkicu"): paper with a line a
 * metre, the walls cut black, windows and doors by their signs, and how long the storey is. Only the look is its own: the
 * camera, the finger and the house are those of [EditAbove], so whatever can be done from above can be done on paper.
 */
internal object SketchPaper {
    val SHEET = Color(0xFFF8F5EE)
    val INK = Color(0xFF1C242C)
    private val GRID = Color(0xFFE6E0D3)
    private val FLOOR = Color(0xFFFFFFFF)
    private val FAINT = Color(0xFF8B8678)

    /** What lies under the walls: the grid, the floors, the stairs, what stands beside the house, and its length and depth. */
    fun DrawScope.under(level: DrawnLevel, y: Double, sight: Over, measurer: TextMeasurer) {
        val b = level.bounds ?: return
        val hair = Stroke(1.dp.toPx())
        fun line(ax: Double, az: Double, bx: Double, bz: Double, ink: Color, wide: Float) {
            val p = sight.at(at(DrawnPoint(ax, az), y, Vec3.ZERO)) ?: return
            val q = sight.at(at(DrawnPoint(bx, bz), y, Vec3.ZERO)) ?: return
            drawLine(ink, p, q, wide)
        }
        val (x0, x1) = floor(b.minX) - AROUND to floor(b.maxX) + 1 + AROUND
        val (z0, z1) = floor(b.minZ) - AROUND to floor(b.maxZ) + 1 + AROUND
        for (i in 0..(x1 - x0).toInt()) line(x0 + i, z0, x0 + i, z1, GRID, 1.dp.toPx())
        for (i in 0..(z1 - z0).toInt()) line(x0, z0 + i, x1, z0 + i, GRID, 1.dp.toPx())
        for (s in level.beside) path(s.polygon, y, Vec3.ZERO, sight)?.let { drawPath(it, FLOOR, 0.5f); drawPath(it, FAINT, style = hair) }
        for (r in level.rooms) path(r.polygon, y, Vec3.ZERO, sight)?.let { drawPath(it, FLOOR) }
        for (s in level.stairs) for (t in s.treads) path(t, y, Vec3.ZERO, sight)?.let { drawPath(it, FAINT, style = hair) }
        for (c in level.chimneys) path(c.polygon, y, Vec3.ZERO, sight)?.let { drawPath(it, FAINT); drawPath(it, INK, style = hair) }
        measure(DrawnPoint(b.minX, b.minZ - OFF), DrawnPoint(b.maxX, b.minZ - OFF), b.maxX - b.minX, y, sight, measurer)
        measure(DrawnPoint(b.minX - OFF, b.minZ), DrawnPoint(b.minX - OFF, b.maxZ), b.maxZ - b.minZ, y, sight, measurer)
    }

    private fun DrawScope.measure(from: DrawnPoint, to: DrawnPoint, length: Double, y: Double, sight: Over, measurer: TextMeasurer) {
        val a = sight.at(at(from, y, Vec3.ZERO)) ?: return
        val b = sight.at(at(to, y, Vec3.ZERO)) ?: return
        val long = hypot(b.x - a.x, b.y - a.y)
        if (long < 1f) return
        val u = (b - a) / long
        val t = Offset(u.x - u.y, u.y + u.x) * 4.dp.toPx()
        drawLine(INK, a, b, 1.dp.toPx())
        for (e in listOf(a, b)) drawLine(INK, e - t, e + t, 1.4.dp.toPx())
        val text = measurer.measure(EditNumbers.say("LENGTH", length), TextStyle(color = INK, fontFamily = MeasureFamily, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        val c = (a + b) / 2f
        // Written along its line, and never upside down.
        val turn = (atan2(b.y - a.y, b.x - a.x) * 180 / PI).toFloat().let { if (it > 90f) it - 180f else if (it <= -90f) it + 180f else it }
        rotate(turn, c) {
            val at = Offset(c.x - text.size.width / 2f, c.y - text.size.height / 2f)
            drawRect(SHEET, at - Offset(4.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(text.size.width + 8.dp.toPx(), text.size.height.toFloat()))
            drawText(text, topLeft = at)
        }
    }

    /** A hole in the wall with its sign: glass a line along it, a door its leaf and the way it swings. */
    fun DrawScope.opening(o: DrawnOpening, y: Double, by: Vec3, sight: Over, lit: Color?) {
        val ink = lit ?: INK
        val thin = 1.2.dp.toPx()
        for (q in o.quads) {
            val p = path(q, y, by, sight) ?: continue
            drawPath(p, FLOOR)
            if (lit != null) drawPath(p, lit, 0.3f)
            drawPath(p, ink, style = Stroke(thin))
            if (q.size < 4 || o.kind !in GLASS) continue
            val a = sight.at(at(between(q[0], q[3]), y, by)) ?: continue
            val b = sight.at(at(between(q[1], q[2]), y, by)) ?: continue
            drawLine(ink, a, b, thin)
        }
        if (o.kind == "GARAGE_DOOR") for (q in o.quads) if (q.size >= 4) {
            val a = sight.at(at(between(q[0], q[3]), y, by)) ?: continue
            val b = sight.at(at(between(q[1], q[2]), y, by)) ?: continue
            drawLine(ink, a, b, 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())))
        }
        for (l in o.leaves) {
            val a = sight.at(at(l.hinge, y, by)) ?: continue
            val b = sight.at(at(l.open, y, by)) ?: continue
            drawLine(ink, a, b, 2.dp.toPx())
            var was = b
            for (p in swing(l)) { val next = sight.at(at(p, y, by)) ?: break; drawLine(ink, was, next, 1.dp.toPx(), alpha = 0.7f); was = next }
        }
    }

    /** The way of a leaf's edge from where it stands open to where it is shut. */
    fun swing(l: DrawnLeaf): List<DrawnPoint> {
        val r = hypot(l.open.x - l.hinge.x, l.open.z - l.hinge.z)
        val from = atan2(l.open.z - l.hinge.z, l.open.x - l.hinge.x)
        var by = atan2(l.shut.z - l.hinge.z, l.shut.x - l.hinge.x) - from
        if (by > PI) by -= 2 * PI else if (by < -PI) by += 2 * PI
        return (1..STEPS).map { i -> (from + by * i / STEPS).let { DrawnPoint(l.hinge.x + r * cos(it), l.hinge.z + r * sin(it)) } }
    }

    private fun between(a: DrawnPoint, b: DrawnPoint) = DrawnPoint((a.x + b.x) / 2, (a.z + b.z) / 2)

    private val GLASS = setOf("WINDOW", "BALCONY_DOOR")
    /** So far the paper's lines go beyond the house, in metres, and so far from it its length is written. */
    private const val AROUND = 12.0
    private const val OFF = 0.9
    private const val STEPS = 10
}
