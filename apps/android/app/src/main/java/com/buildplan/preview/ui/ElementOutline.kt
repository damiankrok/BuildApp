package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.EdgeSource
import com.buildplan.preview.presentation.EdgeTier
import com.buildplan.preview.presentation.FeatureEdges
import com.buildplan.preview.presentation.Stretch
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The lines round a held element: where its own faces end or fold, each with the faces it belongs to, so that only what
 * is turned to the eye is drawn. The element keeps its colours; it is picked out by a thin light line, as the fence is
 * in the plot editor.
 */
internal class ElementOutline(
    /** 6 numbers a line. */
    val lines: FloatArray,
    /** The normals of the two faces that meet there, 6 numbers a line; the same twice at a free edge. */
    private val faces: FloatArray,
) {
    val count: Int get() = lines.size / 6

    /** What it lies in. */
    val box: Bounds = if (lines.isEmpty()) Bounds.EMPTY else {
        val low = FloatArray(3) { Float.MAX_VALUE }
        val high = FloatArray(3) { -Float.MAX_VALUE }
        for (i in lines.indices) { val a = i % 3; if (lines[i] < low[a]) low[a] = lines[i]; if (lines[i] > high[a]) high[a] = lines[i] }
        Bounds(Vec3(low[0].toDouble(), low[1].toDouble(), low[2].toDouble()), Vec3(high[0].toDouble(), high[1].toDouble(), high[2].toDouble()))
    }

    private var moved: FloatArray? = null

    /** The lines where [with] carries them; good until it is asked again. */
    fun carried(with: Stretch): FloatArray {
        val out = moved ?: FloatArray(lines.size).also { moved = it }
        for (i in lines.indices) out[i] = when (i % 3) { 0 -> lines[i] * with.sx + with.tx; 1 -> lines[i] * with.sy + with.ty; else -> lines[i] * with.sz + with.tz }
        return out
    }

    /** Whether line [i] bounds a face that looks towards [eye]. */
    fun faces(eye: Vec3, i: Int): Boolean {
        val k = i * 6
        val x = eye.x - lines[k]; val y = eye.y - lines[k + 1]; val z = eye.z - lines[k + 2]
        return faces[k] * x + faces[k + 1] * y + faces[k + 2] * z > 0 || faces[k + 3] * x + faces[k + 4] * y + faces[k + 5] * z > 0
    }

    companion object {
        /** More lines than this are not an outline any more, but a texture: the longest say enough. */
        const val MOST = 420
        private val PIECES = setOf(GeometryPart.TERRACE_COVER, GeometryPart.DOOR_HANDLE, GeometryPart.WINDOW_HANDLE)

        fun of(o: SceneObject): ElementOutline {
            val parts = o.parts.filter { it.part !in PIECES && it.count >= 3 }.ifEmpty { o.parts }
            val soup = FloatArray(parts.sumOf { it.count / 3 } * 9)
            var at = 0
            for (part in parts) { System.arraycopy(o.positions, part.first * 3, soup, at, part.count / 3 * 9); at += part.count / 3 * 9 }
            val normals = Array(soup.size / 9) { t ->
                fun p(i: Int) = Vec3(soup[t * 9 + i * 3].toDouble(), soup[t * 9 + i * 3 + 1].toDouble(), soup[t * 9 + i * 3 + 2].toDouble())
                ((p(1) - p(0)) cross (p(2) - p(0))).normalized()
            }
            val set = FeatureEdges.compute(listOf(EdgeSource(o.id, "", soup, List(soup.size / 9) { EdgeTier.STRUCTURAL })))
            val found = set.groups.flatMap { g -> List(g.segmentCount) { i -> FloatArray(6) { g.positions[i * 6 + it] } } }
                .sortedByDescending { s -> val x = s[3] - s[0]; val y = s[4] - s[1]; val z = s[5] - s[2]; x * x + y * y + z * z }.take(MOST)
            val lines = FloatArray(found.size * 6)
            val faces = FloatArray(found.size * 6)
            for ((i, s) in found.withIndex()) {
                s.copyInto(lines, i * 6)
                val middle = Vec3((s[0] + s[3]) / 2.0, (s[1] + s[4]) / 2.0, (s[2] + s[5]) / 2.0)
                val near = normals.indices.filter { t -> normals[t] != Vec3.ZERO && touches(soup, t, normals[t], middle) }.map { normals[it] }
                val one = near.firstOrNull() ?: continue
                val two = near.minBy { it dot one }
                for ((k, v) in listOf(one.x, one.y, one.z, two.x, two.y, two.z).withIndex()) faces[i * 6 + k] = v.toFloat()
            }
            return ElementOutline(lines, faces)
        }

        /** Whether [p] lies in triangle [t] or on its rim, within a millimetre or two. */
        private fun touches(soup: FloatArray, t: Int, n: Vec3, p: Vec3): Boolean {
            fun at(i: Int) = Vec3(soup[t * 9 + i * 3].toDouble(), soup[t * 9 + i * 3 + 1].toDouble(), soup[t * 9 + i * 3 + 2].toDouble())
            if (abs((p - at(0)) dot n) > 2e-3) return false
            for (i in 0..2) {
                val a = at(i)
                val side = at((i + 1) % 3) - a
                if (((side cross (p - a)) dot n) < -2e-3 * side.length) return false
            }
            return true
        }
    }
}

/** [seen]: the box the element is seen in while it moves. [strength]: how far the outline has come up, 0…1, read as it is drawn. Redrawn only when the view of the house moves. */
@Composable
internal fun ElementOutlineOverlay(model: PreviewViewModel, outline: ElementOutline, seen: () -> Bounds? = { null }, strength: () -> Float) {
    val path = remember(outline) { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val alpha = strength().coerceIn(0f, 1f)
        if (alpha <= 0.01f) return@Canvas
        val projection = model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt())
        val eye = model.outlineEye()
        path.rewind()
        model.flowPulse
        // It goes with what it goes round, on the way as well as at rest.
        val with = seen()?.let { Stretch.between(outline.box, it) }
        val p = if (with == null) outline.lines else outline.carried(with)
        for (i in 0 until outline.count) {
            if (!outline.faces(eye, i)) continue
            val k = i * 6
            // Both ends or nothing: a line behind the eye has no place on the glass.
            projection.project(p[k].toDouble(), p[k + 1].toDouble(), p[k + 2].toDouble(), {}) { ax, ay ->
                projection.project(p[k + 3].toDouble(), p[k + 4].toDouble(), p[k + 5].toDouble(), {}) { bx, by ->
                    path.moveTo(ax, ay)
                    path.lineTo(bx, by)
                }
            }
        }
        drawPath(path, GLOW, alpha = alpha * 0.07f, style = Stroke(12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, GLOW, alpha = alpha * 0.12f, style = Stroke(6.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, SHADE, alpha = alpha * 0.34f, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, Color.White, alpha = alpha * 0.92f, style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private val GLOW = Color(0xff83ffe0)
private val SHADE = Color(0xff122935)
