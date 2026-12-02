package com.buildplan.preview.camera

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.VisibilityMode
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/**
 * v3.56.0 (OWNER: "kamera wjedzie do tego pomieszczenia"): standing inside a room. The house is opened down to the
 * room's storey and the camera comes to rest at a person's eye height in a corner of the room, looking across it
 * through a wide lens — the place the room's own matters (its name, its area, later its costs) are read from.
 *
 * Pure arithmetic over the room's own floor (its uploaded triangles): where to stand, where to look, and which
 * layers must go for the room to be seen. Presentation only — the room, its walls and the model are untouched.
 */
object RoomView {
    /** A person's eye above the floor. */
    const val EYE_HEIGHT_M = 1.65

    /** How far from the room's sides the eye stands: clear of the wall's thickness and of a leaf swung in. */
    const val INSET_M = 0.5

    /**
     * The lens inside a room: wide, as a phone's wide camera shows a room — about [LENS_ACROSS_DEG] across the
     * picture, whatever the screen's shape. The pose carries the vertical field, so a phone held upright gets a
     * taller one; kept between [LENS_MIN_DEG] and [LENS_MAX_DEG] so nothing is stretched beyond reading.
     */
    const val LENS_ACROSS_DEG = 62.0
    const val LENS_MIN_DEG = 50.0
    const val LENS_MAX_DEG = 96.0

    /** The vertical field for a picture [aspect] wide over high. */
    fun lensFor(aspect: Double): Double {
        val a = if (aspect.isFinite() && aspect > 0.0) aspect else 1.0
        val vertical = Math.toDegrees(2.0 * kotlin.math.atan(kotlin.math.tan(Math.toRadians(LENS_ACROSS_DEG) / 2.0) / a))
        return vertical.coerceIn(LENS_MIN_DEG, LENS_MAX_DEG)
    }

    /** How far below level the eye looks: the far wall's foot is in the picture, the floor does not fill it. */
    const val LOOK_DOWN_DEG = 4.0

    /** How long the camera takes to come in. */
    const val FLIGHT_MS = 1_500L

    /** Where the eye stands and the point it looks at. */
    data class Stand(val eye: Vec3, val lookAt: Vec3)

    /** Whether ([x], [z]) lies on the floor: inside one of its triangles, seen in plan. */
    fun onFloor(room: SceneObject, x: Double, z: Double): Boolean {
        val p = room.positions
        var i = 0
        while (i + 8 < p.size) {
            val ax = p[i].toDouble(); val az = p[i + 2].toDouble()
            val bx = p[i + 3].toDouble(); val bz = p[i + 5].toDouble()
            val cx = p[i + 6].toDouble(); val cz = p[i + 8].toDouble()
            val d1 = (x - bx) * (az - bz) - (ax - bx) * (z - bz)
            val d2 = (x - cx) * (bz - cz) - (bx - cx) * (z - cz)
            val d3 = (x - ax) * (cz - az) - (cx - ax) * (z - az)
            val neg = d1 < 0 || d2 < 0 || d3 < 0
            val pos = d1 > 0 || d2 > 0 || d3 > 0
            if (!(neg && pos)) return true
            i += 9
        }
        return false
    }

    /**
     * Where to stand in [room]: the corner of its box, [INSET_M] in, that lies on its floor and is farthest from the
     * middle of the floor — the longest look across the room. A room whose box corners all lie off its floor (an L, a
     * passage) is entered at the middle of its floor, looking along its longer side. Null for a room with no floor.
     */
    fun stand(room: SceneObject): Stand? {
        val b = room.bounds
        if (b.isEmpty || room.positions.size < 9) return null
        val floorY = b.max.y
        val middle = floorMiddle(room) ?: return null
        val inX = min(INSET_M, (b.max.x - b.min.x) / 2.0)
        val inZ = min(INSET_M, (b.max.z - b.min.z) / 2.0)
        val corners = listOf(
            b.min.x + inX to b.min.z + inZ, b.max.x - inX to b.min.z + inZ,
            b.max.x - inX to b.max.z - inZ, b.min.x + inX to b.max.z - inZ,
        ).filter { (x, z) -> onFloor(room, x, z) }
        val at = corners.maxByOrNull { (x, z) -> (x - middle.first) * (x - middle.first) + (z - middle.second) * (z - middle.second) }
        val eyeY = floorY + EYE_HEIGHT_M
        if (at != null) {
            return Stand(Vec3(at.first, eyeY, at.second), Vec3(middle.first, eyeY, middle.second))
        }
        // from the middle, along the longer side
        val alongX = b.max.x - b.min.x >= b.max.z - b.min.z
        val look = if (alongX) Vec3(b.max.x, eyeY, middle.second) else Vec3(middle.first, eyeY, b.max.z)
        return Stand(Vec3(middle.first, eyeY, middle.second), look)
    }

    /** The middle of the floor: its triangles' area-weighted centre, in plan. */
    fun floorMiddle(room: SceneObject): Pair<Double, Double>? {
        val p = room.positions
        var area = 0.0
        var sx = 0.0
        var sz = 0.0
        var i = 0
        while (i + 8 < p.size) {
            val ax = p[i].toDouble(); val az = p[i + 2].toDouble()
            val bx = p[i + 3].toDouble(); val bz = p[i + 5].toDouble()
            val cx = p[i + 6].toDouble(); val cz = p[i + 8].toDouble()
            val a = kotlin.math.abs((bx - ax) * (cz - az) - (cx - ax) * (bz - az)) / 2.0
            area += a
            sx += a * (ax + bx + cx) / 3.0
            sz += a * (az + bz + cz) / 3.0
            i += 9
        }
        return if (area <= 1e-9) null else sx / area to sz / area
    }

    /**
     * The pose that stands at [stand]: the orbit's focus a short arm ahead of the eye (the camera's nearest
     * distance), so a turn of the finger looks around from nearly where the eye is and does not swing it through
     * the walls; the wide lens; perspective.
     */
    fun pose(camera: OrbitCamera, stand: Stand, aspect: Double = 1.0): OrbitPose {
        val dx = stand.lookAt.x - stand.eye.x
        val dz = stand.lookAt.z - stand.eye.z
        val flat = max(kotlin.math.hypot(dx, dz), 1e-6)
        val down = Math.toRadians(LOOK_DOWN_DEG)
        // unit vector from the eye towards what it looks at, tilted down
        val fx = dx / flat * kotlin.math.cos(down)
        val fz = dz / flat * kotlin.math.cos(down)
        val fy = -kotlin.math.sin(down)
        val arm = camera.minDistance
        val focus = Vec3(stand.eye.x + fx * arm, stand.eye.y + fy * arm, stand.eye.z + fz * arm)
        // OrbitCamera.direction: from the target towards the eye = (cos p sin y, sin p, cos p cos y)
        val pitch = Math.toDegrees(asin((-fy).coerceIn(-1.0, 1.0)))
        val yaw = Math.toDegrees(atan2(-fx, -fz))
        return camera.clamp(OrbitPose(focus, Vec3.ZERO, yaw, pitch, arm, Projection.PERSPECTIVE, lensFor(aspect)))
    }

    /**
     * The layers that leave the room open to the eye: on the lowest storey, the roof and every storey above go
     * (the cutaway); on a storey above, only the roof does. Read from the scene's own storeys.
     */
    fun visibilityFor(scene: ModelScene, room: SceneObject): VisibilityMode =
        if (room.levelId == null || room.levelId == scene.groundLevelId) VisibilityMode.CUTAWAY else VisibilityMode.ROOF_OFF

    /** The rooms of [scene] that can be entered: those with a floor, lowest storey first, then by size, largest first. */
    fun rooms(scene: ModelScene): List<SceneObject> {
        val order = scene.levels.withIndex().associate { (i, l) -> l.id to i }
        return scene.objects.filter { it.kind == "room" && it.positions.size >= 9 }
            .sortedWith(compareBy<SceneObject> { order[it.levelId] ?: Int.MAX_VALUE }.thenByDescending { floorArea(it) })
    }

    /** The floor's area, m², from the triangles of its top face. */
    fun floorArea(room: SceneObject): Double {
        val p = room.positions
        val top = room.bounds.max.y.toFloat()
        var area = 0.0
        var i = 0
        while (i + 8 < p.size) {
            if (kotlin.math.abs(p[i + 1] - top) < 1e-4f && kotlin.math.abs(p[i + 4] - top) < 1e-4f && kotlin.math.abs(p[i + 7] - top) < 1e-4f) {
                val ax = p[i].toDouble(); val az = p[i + 2].toDouble()
                val bx = p[i + 3].toDouble(); val bz = p[i + 5].toDouble()
                val cx = p[i + 6].toDouble(); val cz = p[i + 8].toDouble()
                area += kotlin.math.abs((bx - ax) * (cz - az) - (cx - ax) * (bz - az)) / 2.0
            }
            i += 9
        }
        return area
    }
}
