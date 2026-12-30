package com.buildplan.preview.scene

import com.buildplan.preview.math.Vec3
import kotlin.math.abs

/**
 * A coat of paint is a plate a few millimetres thick on a wall. Its rim is a real face, half a hair wide on the screen,
 * and the sun fell on it from another side than on the wall: a bright dashed line down the middle of a plane that is one
 * colour, wherever a painted wall went on as an unpainted one of the same finish (OWNER, 1435). Paint has no side to be
 * lit: its rim takes the light of the face it belongs to. The corners stay where they are.
 */
internal object Coat {
    /** A plate thicker than this is a thing of its own (a cladding, a board), metres. */
    private const val THIN_M = 0.012

    fun settle(objects: List<SceneObject>): List<SceneObject> = objects.map { o ->
        var tangents: FloatArray? = null
        for (p in o.parts) if (p.part == GeometryPart.SURFACE_REGION && p.motion == null) front(o, p)?.let { face ->
            val to = tangents ?: o.tangents.copyOf().also { tangents = it }
            val q = TangentFrames.fromNormal(face)
            for (t in triangles(p)) if (abs(ModelFrame.triangleNormal(o.positions, t) dot face) < 0.5) {
                for (v in 0..2) q.copyInto(to, t * 12 + v * 4)
                if (Buried.isMarked(o, t)) Buried.hide(to, t)
            }
        }
        tangents?.let {
            SceneObject(
                id = o.id, kind = o.kind, levelId = o.levelId, positions = o.positions, tangents = it, parts = o.parts,
                bounds = o.bounds, triangleCount = o.triangleCount, metadata = o.metadata, moduleParts = o.moduleParts,
            )
        } ?: o
    }

    private fun triangles(p: ScenePart) = p.first / 3 until (p.first + p.count) / 3

    /** Where a thin plate looks to: the way of its two great faces, off the one that is hidden against the wall. Null for anything thicker. */
    private fun front(o: SceneObject, p: ScenePart): Vec3? {
        val area = triangles(p).associateWith { t -> val (a, b, c) = corners(o, t); ((b - a) cross (c - a)).length / 2 }
        val face = ModelFrame.triangleNormal(o.positions, area.maxByOrNull { it.value }?.key ?: return null)
        var low = Double.MAX_VALUE; var high = -Double.MAX_VALUE
        var ahead = 0.0; var back = 0.0
        for ((t, a) in area) {
            for (c in corners(o, t)) { val d = c dot face; if (d < low) low = d; if (d > high) high = d }
            if (high - low > THIN_M) return null
            if (!Buried.isMarked(o, t)) (ModelFrame.triangleNormal(o.positions, t) dot face).let { if (it > 0.99) ahead += a else if (it < -0.99) back += a }
        }
        return if (ahead > 2 * back) face else if (back > 2 * ahead) face * -1.0 else null
    }

    private fun corners(o: SceneObject, t: Int) = Array(3) { v ->
        val i = t * 9 + v * 3
        Vec3(o.positions[i].toDouble(), o.positions[i + 1].toDouble(), o.positions[i + 2].toDouble())
    }
}
