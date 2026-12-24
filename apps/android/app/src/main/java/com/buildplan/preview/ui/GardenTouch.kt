package com.buildplan.preview.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.Plant
import com.buildplan.preview.presentation.PlantGround
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import kotlin.math.max
import kotlin.math.min

/** A plant under a finger, and how high on it the finger is, so that very point stays under the finger. */
internal class PlantHit(val seed: Int, val height: Double)

/** Which plant a touch means. The garden is not in the renderer's pick map, so this is arithmetic on the screen. */
internal object GardenPick {
    /**
     * The nearest plant whose drawn outline, or a circle of [reach] pixels about it when that is larger, holds the
     * touch. [project] takes metres in the plot's frame, height from the lawn. [hidden] says what stands behind a wall.
     */
    fun at(p: Offset, plants: List<Plant>, reach: Float, project: (Double, Double, Double) -> Offset?, hidden: (Plant) -> Boolean = { false }): PlantHit? {
        var best: PlantHit? = null
        var score = 1f
        for (q in plants) {
            val foot = project(q.x, 0.0, q.z) ?: continue
            val top = project(q.x, q.height * 0.9, q.z) ?: continue
            val side = project(q.x + q.spread, 0.0, q.z) ?: continue
            val deep = project(q.x, 0.0, q.z + q.spread) ?: continue
            val wide = max((side - foot).getDistance(), (deep - foot).getDistance()) * 0.92f
            val v = top - foot
            val w = p - foot
            val t = ((v.x * w.x + v.y * w.y) / v.getDistanceSquared().coerceAtLeast(1f)).coerceIn(0f, 1f)
            // A tree is a thin trunk below and a crown above.
            val body = if (q.kind.tree && t < 0.3f) wide * 0.35f else wide
            val d = (w - v * t).getDistance() / max(body, reach)
            if (d >= score || hidden(q)) continue
            score = d
            best = PlantHit(q.seed, t * q.height * 0.9)
        }
        return best
    }

    /** Whether the straight line from the eye to a point meets one of the [walls] on the way. */
    fun behind(eye: Vec3, at: Vec3, walls: List<Bounds>): Boolean {
        val d = at - eye
        return walls.any { b ->
            var near = 0.0
            var far = 0.985
            for ((o, v, lo, hi) in listOf(doubleArrayOf(eye.x, d.x, b.min.x, b.max.x), doubleArrayOf(eye.y, d.y, b.min.y, b.max.y), doubleArrayOf(eye.z, d.z, b.min.z, b.max.z))) {
                if (kotlin.math.abs(v) < 1e-9) { if (o < lo || o > hi) far = -1.0; continue }
                val a = (lo - o) / v
                val c = (hi - o) / v
                near = max(near, min(a, c))
                far = min(far, max(a, c))
            }
            near < far
        }
    }
}

/** The garden as one touch sees it: the camera of that moment and the lot. */
internal class GardenView(model: PreviewViewModel, val ground: PlantGround, private val scene: ModelScene, width: Int, height: Int) {
    private val pose = model.poseAt(System.currentTimeMillis())
    private val eye = model.camera.eye(pose)
    private val projection = SceneProjection(model.camera, pose, width, height, model.contentInsets)
    private val walls by lazy {
        scene.objects.filter { o -> o.hasGeometry && o.parts.any { it.part == GeometryPart.WALL } }.map { it.bounds }
    }

    fun plant(p: Offset, plants: List<Plant>, reach: Float): PlantHit? = GardenPick.at(p, plants, reach,
        { x, y, z -> projection.project<Offset?>(ground.terrain.lift(Vec3(ground.centreX + x, ground.groundY + y, ground.centreZ + z)), { null }) { a, b -> Offset(a, b) } },
        { GardenPick.behind(eye, ground.terrain.lift(Vec3(ground.centreX + it.x, ground.groundY + it.height * 0.6, ground.centreZ + it.z)), walls) })

    /** The place in the garden under a point of the screen, at a height above the lawn. */
    fun place(p: Offset, height: Double = 0.0): Vec3? =
        projection.onGround(p.x, p.y, ground.scenery, height)?.let { Vec3(it.x - ground.centreX, height, it.z - ground.centreZ) }

    /** Lawn, or something growing on it: a hold here opens the garden. */
    fun garden(p: Offset, plants: List<Plant>, reach: Float): Boolean =
        plant(p, plants, reach) != null || place(p)?.let { ground.open(it.x, it.z, 0.15) } == true
}

/**
 * The hands in the garden. A touch that starts on a plant is that plant's: lifted in place it chooses it, moved it
 * carries it. Any other touch is left to the camera. Runs before the camera's own gestures and consumes what it takes.
 */
internal fun Modifier.gardenTouch(model: PreviewViewModel, scene: ModelScene, haptics: HapticFeedback): Modifier {
    val session = model.gardenSession ?: return this
    val ground = model.garden?.ground ?: return this
    return pointerInput(session, ground) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            val view = GardenView(model, ground, scene, size.width, size.height)
            val hit = view.plant(down.position, session.bed.plants, 24.dp.toPx()) ?: return@awaitEachGesture
            val plant = session.bed[hit.seed] ?: return@awaitEachGesture
            down.consume()
            val from = view.place(down.position, hit.height)
            var carried = false
            var allowed = true
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                // A second finger before the plant has moved: it was a pinch all along, and the camera's.
                if (!carried && event.changes.count { it.pressed } > 1) break
                val lost = change == null || change.isConsumed
                event.changes.forEach { it.consume() }
                if (lost) { session.letGo(); break }
                val now = change!!
                if (!carried && (now.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    carried = true
                    session.grab(hit.seed)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                if (carried) {
                    val to = view.place(now.position, hit.height)
                    val leaving = now.position.y > size.height - model.contentInsets.bottom
                    if (from != null && to != null) session.carry(plant.x + to.x - from.x, plant.z + to.z - from.z, leaving)
                    val ok = session.held?.allowed != false
                    if (ok != allowed) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    allowed = ok
                }
                if (!now.pressed) {
                    if (carried) session.drop() else session.choose(hit.seed)
                    if (carried) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    break
                }
            }
        }
    }
}
