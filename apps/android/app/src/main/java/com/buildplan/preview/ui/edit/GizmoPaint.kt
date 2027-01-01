package com.buildplan.preview.ui.edit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Small solids drawn over the house as the camera sees them: cones that move, cubes that size, a ring that turns. They
 * are bodies in the house's own space with a lit and a dark side, so which way each of them points is seen, not guessed.
 */
internal class GizmoPaint {
    private val path = Path()
    private val at = ArrayList<Offset>()

    /** The whole tool: the arm under the finger bright, the others out of its way. [shift]: how far that one stands from where it was taken. */
    fun DrawScope.gizmo(stage: HandleStage, projection: SceneProjection, eye: Vec3, pull: HandleHold?, shift: Vec3, alpha: Float) {
        val unit = 1.dp.toPx() / stage.scale
        val free = pull != null && stage.arm(pull.handle.key)?.grip?.kind == Grip.Kind.FREE
        val two = pull?.let { stage.arm(it.handle.key) }?.grip?.both
        // The far arms first.
        for (a in stage.arms.filter { it.seen }.sortedByDescending { (it.tip - eye).length }) {
            val g = a.grip
            val held = pull?.handle?.key == g.handle.key
            val strong = alpha * if (pull == null || held || free && g.kind == Grip.Kind.ARROW || two != null && (two.first === g || two.second === g)) 1f else 0.25f
            val colour = if (held) MINT else TINTS.getValue(g.tint)
            when (g.kind) {
                Grip.Kind.FREE -> ball(a.tipAt, 9.5.dp.toPx(), if (held) MINT else Color.White, strong)
                Grip.Kind.GHOST -> if (pull == null) rod(projection, eye, a.foot, a.tip, g.way, 1.9 * unit, Color.White, 0.3f * strong)
                Grip.Kind.TILE -> tile(a, if (held) MINT else colour, strong, held)
                Grip.Kind.FACE -> {
                    ball(a.footAt, 8.dp.toPx(), if (held) MINT else Color.White, strong)
                    if (a.clear) {
                        rod(projection, eye, a.foot + g.way * (9 * unit), a.tip - g.way * (HEAD * unit), g.way, 2.6 * unit, colour, strong)
                        cone(projection, eye, a.tip - g.way * (HEAD * unit), g.way, 8.6 * unit, HEAD * unit, colour, strong)
                    }
                }
                Grip.Kind.CORNER -> ball(a.tipAt, (if (held) 11 else 9).dp.toPx(), colour, strong)
                Grip.Kind.RING -> turning(stage, projection, eye, pull.takeIf { held }, colour, strong, unit)
                Grip.Kind.SIZE -> {
                    if (g.own == null) edge(g.handle.point + if (held) shift else Vec3.ZERO, a.tipAt, projection, colour, if (held) strong else 0.75f * strong, held)
                    val neck = a.tip - g.way * (7.5 * unit)
                    rod(projection, eye, a.foot, neck, g.way, 2.6 * unit, colour, strong)
                    cube(projection, eye, neck, g.way, 7.5 * unit, colour, strong)
                }
                Grip.Kind.ARROW -> {
                    val foot = if (g.lone) a.foot + g.way * (HEAD * unit) else a.foot
                    rod(projection, eye, foot, a.tip - g.way * (HEAD * unit), g.way, 2.6 * unit, colour, strong)
                    if (g.lone) cone(projection, eye, foot, g.way * -1.0, 8.6 * unit, HEAD * unit, colour, strong)
                    cone(projection, eye, a.tip - g.way * (HEAD * unit), g.way, 8.6 * unit, HEAD * unit, colour, strong)
                    if (g.lone) projection.project(stage.centre, {}) { x, y -> ball(Offset(x, y), 8.5.dp.toPx(), if (held) MINT else Color.White, strong) }
                }
            }
        }
    }

    /** The square between two arms, in the colour of the way it does not go. */
    private fun DrawScope.tile(a: HandleStage.Arm, colour: Color, alpha: Float, held: Boolean) {
        path.rewind()
        for ((k, p) in a.cornersAt.withIndex()) if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        path.close()
        drawPath(path, colour, (if (held) 0.72f else 0.46f) * alpha)
        drawPath(path, INK, 0.8f * alpha, Stroke(3.2.dp.toPx(), join = StrokeJoin.Round))
        drawPath(path, colour, alpha, Stroke(1.6.dp.toPx(), join = StrokeJoin.Round))
    }

    /** The flat side under the finger, [shift] from where it stood: filled thinly, its edge a fine line. */
    fun DrawScope.face(face: FlatFace, projection: SceneProjection, shift: Vec3, alpha: Float) {
        path.rewind()
        path.fillType = if (face.pieces.size > 1 && face.pieces[0].size == 3) androidx.compose.ui.graphics.PathFillType.NonZero else androidx.compose.ui.graphics.PathFillType.EvenOdd
        for (piece in face.pieces) {
            at.clear()
            for (p in piece) projection.project(p + shift, {}) { x, y -> at += Offset(x, y) }
            if (at.size < piece.size) continue
            for ((k, p) in at.withIndex()) if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            path.close()
        }
        drawPath(path, MINT, 0.2f * alpha)
        path.rewind()
        path.fillType = androidx.compose.ui.graphics.PathFillType.NonZero
        for (i in 0 until face.border.size / 2) projection.project(face.border[i * 2] + shift, {}) { ax, ay -> projection.project(face.border[i * 2 + 1] + shift, {}) { bx, by -> path.moveTo(ax, ay); path.lineTo(bx, by) } }
        drawPath(path, MINT, 0.9f * alpha, Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
    }

    /** Which edge an arm in the middle speaks of: a point on it, and while it is pulled a line to it. */
    private fun DrawScope.edge(at: Vec3, from: Offset, projection: SceneProjection, colour: Color, alpha: Float, held: Boolean) {
        projection.project(at, {}) { x, y ->
            val p = Offset(x, y)
            if (held) drawLine(colour, from, p, 1.4.dp.toPx(), alpha = 0.7f * alpha, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
            drawCircle(INK, 4.6.dp.toPx(), p, 0.85f * alpha)
            drawCircle(colour, 3.dp.toPx(), p, alpha)
        }
    }

    /** The ring with its marks, which go round as the thing does. */
    private fun DrawScope.turning(stage: HandleStage, projection: SceneProjection, eye: Vec3, pull: HandleHold?, colour: Color, alpha: Float, unit: Double) {
        ring(stage, eye, colour, alpha)
        val n = stage.ring.size
        if (stage.sided) {
            // Up is steeper, down is gentler: an arrow's head at each end of its two sides.
            for (i in 0 until n) if (stage.ringAt[i] != null) for (s in intArrayOf(1, -1)) {
                if (stage.ringAt[(i + s + n) % n] != null) continue
                val way = (stage.ring[(i + s + n) % n] - stage.ring[i]).normalized()
                cone(projection, eye, stage.ring[i], way, 8.6 * unit, HEAD * unit, colour, alpha)
            }
        } else if (pull == null) for (k in 0 until 4) stage.ringAt[k * n / 4]?.let { ball(it, 6.5.dp.toPx(), colour, alpha) }
        if (pull == null) return
        projection.project(pull.point, {}) { x, y -> ball(Offset(x, y), 9.5.dp.toPx(), MINT, alpha) }
        projection.project(pull.from, {}) { x, y -> drawCircle(Color.White, 3.dp.toPx(), Offset(x, y), 0.8f * alpha) }
    }

    /** A convex body: [faces] name its [points] in order. Its near sides only, each as bright as it is turned to the light. */
    fun DrawScope.body(projection: SceneProjection, eye: Vec3, points: List<Vec3>, faces: List<IntArray>, colour: Color, alpha: Float) {
        at.clear()
        for (p in points) projection.project(p, { return }) { x, y -> at += Offset(x, y) }
        val mid = points.reduce(Vec3::plus) * (1.0 / points.size)
        val seen = faces.mapNotNull { f ->
            val n = ((points[f[1]] - points[f[0]]) cross (points[f[2]] - points[f[0]])).normalized().let { if ((it dot (points[f[0]] - mid)) < 0) it * -1.0 else it }
            if ((n dot (eye - points[f[0]])) > 0) f to n else null
        }
        // The dark edge first, all round, then the sides over it.
        for ((f, _) in seen) { trace(f); drawPath(path, INK, 0.9f * alpha, Stroke(3.2.dp.toPx(), join = StrokeJoin.Round)) }
        for ((f, n) in seen) {
            val lit = max(0.0, n dot LIGHT).toFloat()
            val c = if (lit > 0.75f) lerp(colour, Color.White, (lit - 0.75f) * 1.1f) else lerp(INK, colour, 0.58f + 0.56f * lit)
            trace(f)
            drawPath(path, c, alpha, Stroke(0.9.dp.toPx(), join = StrokeJoin.Round))
            drawPath(path, c, alpha)
        }
    }

    private fun trace(f: IntArray) {
        path.rewind()
        for ((k, i) in f.withIndex()) if (k == 0) path.moveTo(at[i].x, at[i].y) else path.lineTo(at[i].x, at[i].y)
        path.close()
    }

    fun DrawScope.cone(projection: SceneProjection, eye: Vec3, base: Vec3, way: Vec3, radius: Double, height: Double, colour: Color, alpha: Float) {
        val (a, b) = across(way)
        val rim = List(SIDES) { k -> (2 * PI * k / SIDES).let { t -> base + a * (cos(t) * radius) + b * (sin(t) * radius) } }
        body(projection, eye, rim + (base + way * height), CONE, colour, alpha)
    }

    fun DrawScope.rod(projection: SceneProjection, eye: Vec3, from: Vec3, to: Vec3, way: Vec3, radius: Double, colour: Color, alpha: Float) {
        val (a, b) = across(way)
        fun rim(o: Vec3) = List(ROD_SIDES) { k -> (2 * PI * k / ROD_SIDES).let { t -> o + a * (cos(t) * radius) + b * (sin(t) * radius) } }
        body(projection, eye, rim(from) + rim(to), ROD, colour, alpha)
    }

    fun DrawScope.cube(projection: SceneProjection, eye: Vec3, middle: Vec3, way: Vec3, half: Double, colour: Color, alpha: Float) {
        // Level and plumb across its arm, as the house is.
        val b = (if (kotlin.math.abs(way.y) > 0.9) Vec3(1.0, 0.0, 0.0) else Vec3.UP cross way).normalized()
        val c = way cross b
        val points = List(8) { k -> middle + way * (if (k and 1 == 0) -half else half) + b * (if (k and 2 == 0) -half else half) + c * (if (k and 4 == 0) -half else half) }
        body(projection, eye, points, CUBE, colour, alpha)
    }

    fun DrawScope.ball(at: Offset, radius: Float, colour: Color, alpha: Float) {
        drawCircle(INK, radius + 1.8.dp.toPx(), at, 0.9f * alpha)
        drawCircle(Brush.radialGradient(listOf(lerp(colour, Color.White, 0.75f), colour, lerp(INK, colour, 0.62f)), at + Offset(-0.35f, -0.42f) * radius, radius * 1.7f), radius, at, alpha)
    }

    /** The ring, its far side fainter than its near one. */
    fun DrawScope.ring(stage: HandleStage, eye: Vec3, colour: Color, alpha: Float) {
        val n = stage.ringAt.size
        val to = eye - stage.centre
        for (near in listOf(false, true)) {
            path.rewind()
            for (i in 0 until n) {
                val a = stage.ringAt[i] ?: continue
                val b = stage.ringAt[(i + 1) % n] ?: continue
                if (((stage.ring[i] - stage.centre) dot to) >= 0 != near) continue
                path.moveTo(a.x, a.y); path.lineTo(b.x, b.y)
            }
            val k = if (near) alpha else 0.55f * alpha
            fun line(c: Color, wide: Float, strong: Float) = drawPath(path, c, k * strong, Stroke(wide.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            line(INK, 9f, 0.9f)
            line(lerp(INK, colour, 0.72f), 5.6f, 1f)
            line(colour, 3.6f, 1f)
            line(lerp(colour, Color.White, 0.7f), 1.2f, 1f)
        }
    }

    private fun across(way: Vec3): Pair<Vec3, Vec3> {
        val a = (if (kotlin.math.abs(way.y) > 0.9) Vec3(1.0, 0.0, 0.0) else Vec3.UP).let { (it cross way).normalized() }
        return a to (way cross a)
    }

    companion object {
        val INK = Color(0xff122935)
        val MINT = Color(0xff83ffe0)
        private const val HEAD = 21.0
        private val TINTS = mapOf(
            Grip.Tint.ALONG to Color(0xffff7a66), Grip.Tint.ACROSS to Color(0xff8fe07f), Grip.Tint.UP to Color(0xff6fb2ff), Grip.Tint.TURN to Color(0xffffc65c),
            Grip.Tint.FACE to MINT,
        )
        private const val SIDES = 14
        private const val ROD_SIDES = 8
        private val LIGHT = Vec3(0.38, 0.82, 0.43).normalized()
        private val CONE = List(SIDES) { k -> intArrayOf(k, (k + 1) % SIDES, SIDES) } + IntArray(SIDES) { it }
        private val ROD = List(ROD_SIDES) { k -> intArrayOf(k, (k + 1) % ROD_SIDES, (k + 1) % ROD_SIDES + ROD_SIDES, k + ROD_SIDES) } + IntArray(ROD_SIDES) { it } + IntArray(ROD_SIDES) { it + ROD_SIDES }
        val CUBE = listOf(intArrayOf(0, 1, 3, 2), intArrayOf(4, 5, 7, 6), intArrayOf(0, 1, 5, 4), intArrayOf(2, 3, 7, 6), intArrayOf(0, 2, 6, 4), intArrayOf(1, 3, 7, 5))
    }
}
