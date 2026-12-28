package com.buildplan.preview.camera

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.math.clamp
import com.buildplan.preview.math.wrapDegrees
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

enum class Projection { PERSPECTIVE, ORTHOGRAPHIC }

/**
 * Where the camera is, as state rather than as an accumulated transform.
 *
 * Gestures change these numbers and the matrix is derived from them every
 * frame. That is what keeps orbit, pinch, pan and the presets consistent: a
 * preset is a pose, not a special animation path, and nothing can drift.
 *
 * `focus` is what the camera orbits — the framed object or the whole house —
 * and `pan` is the separate screen-space displacement the user has dragged on
 * top of it. Keeping them apart means "frame this" can replace the focus
 * without silently inheriting an old pan.
 */
data class OrbitPose(
    val focus: Vec3,
    val pan: Vec3,
    /** Degrees around +y. 0 looks at the front facade. */
    val yawDeg: Double,
    /** Degrees above the horizon. 0 is eye level, 90 straight down. */
    val pitchDeg: Double,
    /** Eye distance from the target, and the only zoom scalar in both projections. */
    val distance: Double,
    val projection: Projection = Projection.PERSPECTIVE,
    /**
     * v3.56.0: the lens, as a vertical field of view in degrees; 0 is the camera's own ([OrbitCamera.fovDeg]). Only a
     * pose standing inside a room carries one (a wide lens, [RoomView.lensFor]): every fit and every named view is
     * made for the camera's own field and puts it back.
     */
    val lensDeg: Double = 0.0,
) {
    val target: Vec3 get() = focus + pan
}

/**
 * The orbit camera's rules: the clamps, the gesture arithmetic and framing.
 *
 * Pure and immutable — every operation takes a pose and returns one — so the
 * whole interaction model is unit-testable without a GPU.
 */
class OrbitCamera(
    val sceneBounds: Bounds,
    /** Vertical field of view, degrees. Also sets the orthographic extent. */
    val fovDeg: Double = 45.0,
    /**
     * The points "the whole house" is framed by in perspective: the corners of each object's own box
     * (variant C). An L-shaped house leaves an empty corner in its one big box — over a rear terrace,
     * behind a garage wing — and fitting that corner framed the house small and off to one side.
     * Empty: the scene box's corners, as before.
     */
    hull: List<Vec3> = emptyList(),
) {
    private val framePoints: List<Vec3> = hull.ifEmpty { sceneBounds.corners() }

    /** The vertical field of view [pose] is drawn with: its own lens, or the camera's. */
    fun fovOf(pose: OrbitPose): Double = if (pose.lensDeg > 0.0) pose.lensDeg else fovDeg

    private val sceneRadius: Double = max(sceneBounds.radius, 0.5)

    /** Close enough to read a window reveal, never inside the walls. */
    val minDistance: Double = max(0.35, sceneRadius * 0.08)

    /** Far enough to see the site, never so far the house is a dot. */
    val maxDistance: Double = sceneRadius * 14.0

    fun clamp(pose: OrbitPose): OrbitPose = pose.copy(
        yawDeg = wrapDegrees(pose.yawDeg),
        pitchDeg = clamp(pose.pitchDeg, MIN_PITCH, MAX_PITCH),
        distance = clamp(pose.distance, minDistance, maxDistance),
    )

    /** One-finger drag. */
    fun orbit(pose: OrbitPose, deltaYawDeg: Double, deltaPitchDeg: Double): OrbitPose =
        clamp(pose.copy(yawDeg = pose.yawDeg + deltaYawDeg, pitchDeg = pose.pitchDeg + deltaPitchDeg))

    /** Pinch. `factor` below 1 moves the camera closer. */
    fun zoom(pose: OrbitPose, factor: Double): OrbitPose =
        clamp(pose.copy(distance = pose.distance * factor))

    /**
     * A pinch toward the fingers (round D): zoom by [factor], then pan so that the point of the focus plane under
     * the fingers stays under them. [offsetXPx], [offsetYPx]: the fingers' midpoint from the centre of the drawn
     * frame (screen axes, y down); [frameScale]: the frame's uniform scale ([ContentFrame.scale]). The factor used
     * is the one the clamp allowed, so a pinch at the distance limit does not slide the house sideways.
     */
    fun zoomAt(pose: OrbitPose, factor: Double, offsetXPx: Double, offsetYPx: Double, frameScale: Double, viewportHeightPx: Int): OrbitPose {
        val zoomed = zoom(pose, factor)
        val wpp = worldPerPixel(pose, viewportHeightPx)
        if (wpp <= 0.0 || frameScale <= 0.0 || pose.distance <= 0.0 || offsetXPx.isNaN() || offsetYPx.isNaN()) return zoomed
        val applied = zoomed.distance / pose.distance
        val k = (1.0 - applied) * wpp / frameScale
        val b = basis(pose)
        return zoomed.copy(pan = zoomed.pan + b.right * (offsetXPx * k) + b.up * (-offsetYPx * k))
    }

    /**
     * World units covered by one screen pixel at the focus plane.
     *
     * The same in both projections by construction: the orthographic extent is
     * defined as the perspective frustum's height at the focus distance, so
     * panning and zooming feel identical whichever projection is active.
     */
    fun worldPerPixel(pose: OrbitPose, viewportHeightPx: Int): Double {
        if (viewportHeightPx <= 0) return 0.0
        return 2.0 * pose.distance * tan(Math.toRadians(fovOf(pose)) / 2.0) / viewportHeightPx
    }

    /** Half-height of the orthographic box, derived from the same zoom scalar. */
    fun orthoHalfHeight(pose: OrbitPose): Double = pose.distance * tan(Math.toRadians(fovDeg) / 2.0)

    /**
     * Two-finger drag. `dx`/`dy` are finger movement in pixels, screen axes
     * (y down). The model follows the fingers, so the target moves the other
     * way.
     */
    fun pan(pose: OrbitPose, dxPx: Double, dyPx: Double, viewportHeightPx: Int, frameScale: Double = 1.0): OrbitPose {
        if (frameScale <= 0.0 || !frameScale.isFinite() || !dxPx.isFinite() || !dyPx.isFinite()) return pose
        // Both components of the same two-finger gesture use the scale of the visible frame.
        val scale = worldPerPixel(pose, viewportHeightPx) / frameScale
        if (scale <= 0.0) return pose
        val basis = basis(pose)
        val delta = (basis.right * (-dxPx * scale)) + (basis.up * (dyPx * scale))
        return pose.copy(pan = pose.pan + delta)
    }

    /** The eye position for a pose. */
    fun eye(pose: OrbitPose): Vec3 = pose.target + direction(pose) * eyeDistance(pose)

    /**
     * How far the eye stands from the target. In perspective that is the pose's distance. In a parallel view the
     * distance is only the zoom (the orthographic extent), and a box fit on a wide window can make it shorter than
     * the house is deep: the eye would stand inside the house and the near plane cut its front away (MARCOWKI-UI,
     * audit round 2). There the eye steps back outside the whole scene; a parallel image does not change with it.
     */
    fun eyeDistance(pose: OrbitPose): Double =
        if (pose.projection == Projection.ORTHOGRAPHIC) {
            max(pose.distance, (pose.target - sceneBounds.center).length + sceneRadius + minDistance)
        } else {
            pose.distance
        }

    /** Unit vector from the target towards the eye. */
    fun direction(pose: OrbitPose): Vec3 {
        val p = Math.toRadians(pose.pitchDeg)
        val y = Math.toRadians(pose.yawDeg)
        return Vec3(cos(p) * sin(y), sin(p), cos(p) * cos(y))
    }

    data class Basis(val right: Vec3, val up: Vec3, val forward: Vec3)

    /**
     * Camera axes in world space, for pan and for the view matrix. "Right" comes from the yaw alone, so it turns
     * evenly all the way to the zenith. Taken from the world's up it had to change its reference near the top, and
     * the picture spun round at once as the camera passed over the roof.
     */
    fun basis(pose: OrbitPose): Basis {
        val forward = (direction(pose) * -1.0).normalized()
        val y = Math.toRadians(pose.yawDeg)
        val right = Vec3(cos(y), 0.0, -sin(y))
        return Basis(right, (right cross forward).normalized(), forward)
    }

    /**
     * The distance at which `bounds` fills the viewport with a margin. Framing
     * uses the bounding sphere, so it is correct from every angle rather than
     * only from the one the user happens to be at.
     */
    fun distanceToFit(bounds: Bounds, margin: Double = 1.35, aspect: Double = 1.0): Double {
        val radius = max(bounds.radius, 0.25)
        // On a portrait viewport the horizontal field is the narrower one;
        // fitting only the vertical would crop the model at both sides.
        val narrower = tan(Math.toRadians(fovDeg) / 2.0) * if (aspect.isFinite() && aspect > 0.0) minOf(1.0, aspect) else 1.0
        return clamp(radius / narrower * margin, minDistance, maxDistance)
    }

    /**
     * Frame `bounds`, keeping the current angles unless new ones are given.
     * The pan is dropped: after "frame this" the object is centred, which is
     * the whole point of the action.
     */
    fun frame(
        pose: OrbitPose,
        bounds: Bounds,
        yawDeg: Double = pose.yawDeg,
        pitchDeg: Double = pose.pitchDeg,
        projection: Projection = pose.projection,
        margin: Double = 1.35,
        /** Viewport width over height; below 1 the fit is made to the narrower, horizontal field. */
        aspect: Double = 1.0,
    ): OrbitPose {
        if (bounds.isEmpty) return pose
        // A pane or a slab has almost no thickness; give it an extent so
        // framing it does not slam the camera onto the minimum distance.
        val padded = if (bounds.radius < 0.25) bounds.padded(0.25) else bounds
        return clamp(
            pose.copy(
                lensDeg = 0.0,
                focus = padded.center,
                pan = Vec3.ZERO,
                yawDeg = yawDeg,
                pitchDeg = pitchDeg,
                distance = distanceToFit(padded, margin, aspect),
                projection = projection,
            ),
        )
    }

    /**
     * The half-extents a fit may fill, as multiples of tan(fov / 2): the
     * horizontal and the vertical span of the space the image lands in
     * ([ContentFrame.fitSpan]). A square viewport with no chrome is (1, 1).
     */
    data class FitSpan(val horizontal: Double, val vertical: Double) {
        companion object {
            val SQUARE = FitSpan(1.0, 1.0)
        }
    }

    /**
     * The perspective distance at which the eight corners of `bounds`, seen at
     * [yawDeg] / [pitchDeg], lie inside [span] with [margin] to spare. Tighter
     * than [distanceToFit]: a bounding sphere over-covers a house's box by a
     * third or more at a three-quarter view, and with a margin on top the
     * whole house was framed at half the free space (finish review, F-01).
     */
    fun distanceToFitBox(bounds: Bounds, yawDeg: Double, pitchDeg: Double, span: FitSpan, margin: Double): Double {
        val tanHalf = tan(Math.toRadians(fovDeg) / 2.0)
        val th = tanHalf * max(span.horizontal, 0.05) / margin
        val tv = tanHalf * max(span.vertical, 0.05) / margin
        val b = basis(OrbitPose(bounds.center, Vec3.ZERO, yawDeg, pitchDeg, 1.0, Projection.PERSPECTIVE))
        var distance = 0.0
        for (corner in bounds.corners()) {
            val q = corner - bounds.center
            // Depth in front of the eye is distance + q·forward; the corner must sit inside both half-fields there.
            val needed = max(kotlin.math.abs(q dot b.right) / th, kotlin.math.abs(q dot b.up) / tv) - (q dot b.forward)
            distance = max(distance, needed)
        }
        return clamp(distance, minDistance, maxDistance)
    }

    /**
     * Straight over [box], all but plumb so its walls still stand, through a long lens: from far up a wall's top and its
     * foot are nearly one place. The front of the house is at the foot of the picture.
     */
    fun overStorey(pose: OrbitPose, box: Bounds, span: FitSpan): OrbitPose {
        val long = OrbitCamera(sceneBounds, OVER_LENS)
        return clamp(pose.copy(lensDeg = OVER_LENS, focus = box.center, pan = Vec3.ZERO, yawDeg = 0.0, pitchDeg = OVER_PITCH,
            distance = long.distanceToFitBox(box, 0.0, OVER_PITCH, span, OVER_MARGIN), projection = Projection.PERSPECTIVE))
    }

    /** Frame the whole of `bounds` by its box, in perspective, at the given angles (home, "Cały dom", "Dopasuj"). */
    fun frameBox(pose: OrbitPose, bounds: Bounds, yawDeg: Double, pitchDeg: Double, span: FitSpan, margin: Double = BOX_MARGIN): OrbitPose {
        if (bounds.isEmpty) return pose
        if (bounds == sceneBounds) return frameWhole(pose, yawDeg, pitchDeg, span, margin)
        return clamp(
            pose.copy(
                lensDeg = 0.0,
                focus = bounds.center,
                pan = Vec3.ZERO,
                yawDeg = yawDeg,
                pitchDeg = pitchDeg,
                distance = distanceToFitBox(bounds, yawDeg, pitchDeg, span, margin),
                projection = Projection.PERSPECTIVE,
            ),
        )
    }

    /**
     * The whole house in perspective at the given angles, framed by [framePoints] and CENTRED: the
     * focus moves (within the house) until the points' projected extent is symmetric in the free
     * span, then the distance is the nearest at which every point lies inside it with [margin] to
     * spare. A few fixed-point steps settle it; the projection is not linear, so the last distance
     * is computed again for the final focus.
     */
    fun frameWhole(pose: OrbitPose, yawDeg: Double, pitchDeg: Double, span: FitSpan, margin: Double = BOX_MARGIN): OrbitPose {
        val tanHalf = tan(Math.toRadians(fovDeg) / 2.0)
        val th = tanHalf * max(span.horizontal, 0.05) / margin
        val tv = tanHalf * max(span.vertical, 0.05) / margin
        val b = basis(OrbitPose(sceneBounds.center, Vec3.ZERO, yawDeg, pitchDeg, 1.0, Projection.PERSPECTIVE))
        var focus = sceneBounds.center
        var distance = fitDistance(focus, b, th, tv)
        repeat(CENTRING_STEPS) {
            var minX = Double.MAX_VALUE
            var maxX = -Double.MAX_VALUE
            var minY = Double.MAX_VALUE
            var maxY = -Double.MAX_VALUE
            for (p in framePoints) {
                val q = p - focus
                val depth = max(distance + (q dot b.forward), 1e-6)
                val x = (q dot b.right) / depth
                val y = (q dot b.up) / depth
                minX = minOf(minX, x); maxX = max(maxX, x)
                minY = minOf(minY, y); maxY = max(maxY, y)
            }
            focus = focus + b.right * ((minX + maxX) / 2.0 * distance) + b.up * ((minY + maxY) / 2.0 * distance)
            distance = fitDistance(focus, b, th, tv)
        }
        return clamp(
            pose.copy(
                lensDeg = 0.0,
                focus = focus,
                pan = Vec3.ZERO,
                yawDeg = yawDeg,
                pitchDeg = pitchDeg,
                distance = distance,
                projection = Projection.PERSPECTIVE,
            ),
        )
    }

    /** The nearest perspective distance from [focus] at which every frame point lies inside the half-fields [th], [tv]. */
    private fun fitDistance(focus: Vec3, b: Basis, th: Double, tv: Double): Double {
        var distance = 0.0
        for (p in framePoints) {
            val q = p - focus
            distance = max(distance, max(kotlin.math.abs(q dot b.right) / th, kotlin.math.abs(q dot b.up) / tv) - (q dot b.forward))
        }
        return clamp(distance, minDistance, maxDistance)
    }

    /**
     * The orthographic zoom at which the eight corners of `bounds`, seen at [yawDeg] / [pitchDeg], lie inside [span]
     * with [margin] to spare (MARCOWKI-UI). The orthographic extent is the perspective frustum's at the focus
     * distance, so the same span reads the same way; there is no depth term. A bounding sphere fitted to a square
     * cut a long elevation at both sides of a portrait phone, and its off-centre box at one side ("Z prawej").
     */
    fun orthographicDistanceToFitBox(bounds: Bounds, yawDeg: Double, pitchDeg: Double, span: FitSpan, margin: Double): Double {
        val tanHalf = tan(Math.toRadians(fovDeg) / 2.0)
        val th = tanHalf * max(span.horizontal, 0.05) / margin
        val tv = tanHalf * max(span.vertical, 0.05) / margin
        val b = basis(OrbitPose(bounds.center, Vec3.ZERO, yawDeg, pitchDeg, 1.0, Projection.ORTHOGRAPHIC))
        var distance = 0.0
        for (corner in bounds.corners()) {
            val q = corner - bounds.center
            distance = max(distance, max(kotlin.math.abs(q dot b.right) / th, kotlin.math.abs(q dot b.up) / tv))
        }
        return clamp(distance, minDistance, maxDistance)
    }

    /** Frame the whole of `bounds` by its box, orthographically, at the given angles (elevations, plans, parallel views). */
    fun frameBoxOrthographic(pose: OrbitPose, bounds: Bounds, yawDeg: Double, pitchDeg: Double, span: FitSpan, margin: Double = BOX_MARGIN): OrbitPose {
        if (bounds.isEmpty) return pose
        return clamp(
            pose.copy(
                lensDeg = 0.0,
                focus = bounds.center,
                pan = Vec3.ZERO,
                yawDeg = yawDeg,
                pitchDeg = pitchDeg,
                distance = orthographicDistanceToFitBox(bounds, yawDeg, pitchDeg, span, margin),
                projection = Projection.ORTHOGRAPHIC,
            ),
        )
    }

    /**
     * Whole house: the pose Reset returns to, fitted by the house's box to the
     * [span] the chrome leaves free ([ContentFrame.fitSpan]) — on a portrait
     * phone the horizontal field is the narrower one, and the house fills it
     * up to [BOX_MARGIN], not a bounding sphere's worth less.
     */
    fun home(span: FitSpan = FitSpan.SQUARE): OrbitPose = frameWhole(
        OrbitPose(sceneBounds.center, Vec3.ZERO, HOME_YAW, HOME_PITCH, sceneRadius * 3, Projection.PERSPECTIVE),
        HOME_YAW,
        HOME_PITCH,
        span,
    )

    /** Near/far planes that hold the whole scene however far the camera is. */
    fun clipPlanes(pose: OrbitPose): Pair<Double, Double> {
        val eyeAt = eyeDistance(pose)
        val far = eyeAt + sceneRadius * 4.0
        val near = max(0.05, minOf(eyeAt * 0.02, sceneRadius * 0.02))
        return near to far
    }

    companion object {
        /**
         * Never let the house turn over; a little below level at most (round D): far enough to look up at the
         * eaves, never under the slabs, where the ground and its shadow have no underside.
         */
        const val MIN_PITCH = -10.0
        const val MAX_PITCH = 89.0

        /** The camera over an open storey: how steep, through what lens, with what room round the walls. */
        const val OVER_PITCH = 84.0
        const val OVER_LENS = 24.0
        private const val OVER_MARGIN = 1.1

        /** A three-quarter view that reads as a building rather than a facade. */
        const val HOME_YAW = 35.0
        const val HOME_PITCH = 22.0

        /** The box's corners stop short of the free half-field's edge: a clear gap to the chrome, and the house large. */
        const val BOX_MARGIN = 1.12

        /** How many times the whole-house fit re-centres its focus: the extent is symmetric to a pixel by then. */
        private const val CENTRING_STEPS = 4
    }
}
