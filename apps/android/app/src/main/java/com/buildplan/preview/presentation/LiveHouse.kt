package com.buildplan.preview.presentation

import com.buildplan.preview.edit.EditPreview
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart
import com.buildplan.preview.scene.TangentFrames

/**
 * What a change under the finger makes of the open storey, or of the whole house, drawn in the house's own place until the changed house stands:
 * the engine's answer, in the picture's frame. Nothing here is the house; it goes with the finger or with the next answer.
 */
internal class LiveHouse(
    /** The scene it was asked of: over any other it means nothing. */
    val of: Any?,
    /** Things that come out in another shape, or are new. */
    val made: List<SceneObject>,
    /** Things that have only gone from their place, and how far. */
    val moved: Map<String, Vec3>,
    /** What [made] stands in for, and what would be no more. */
    val hidden: Set<String>,
    /** The thing under the finger when it is carried as a whole, and how far it had gone when this was asked. */
    val carried: String?,
    val gone: Vec3,
) {
    /** How far [id] is drawn from where this answer has it when the thing in hand has gone [now]: what goes with the thing goes with the finger. */
    fun lead(id: String, now: Vec3): Vec3 {
        if (carried == null) return Vec3.ZERO
        val with = id == carried || moved[id]?.let { (it - gone).length < SAME_M } == true
        return if (with) now - gone else Vec3.ZERO
    }

    /** Where [id] stands now, from its place in the house. */
    fun place(id: String, now: Vec3): Vec3 = (moved[id] ?: Vec3.ZERO) + lead(id, now)

    companion object {
        private const val SAME_M = 0.004

        /** Before the first answer: the thing goes with the finger, and what is [set] in it. */
        fun begun(of: Any?, target: String, set: Collection<String>): LiveHouse =
            LiveHouse(of, emptyList(), (set + target).associateWith { Vec3.ZERO }, emptySet(), target, Vec3.ZERO)

        /** [cut]: the height an object of the open storey ends at, when it goes on over the ceiling. */
        fun of(scene: ModelScene?, p: EditPreview, carried: String?, gone: Vec3, cut: (String) -> Double?): LiveHouse {
            val made = p.solids.groupBy { it.id }.mapNotNull { (id, solids) ->
                val was = scene?.objectById(id)
                val parts = ArrayList<ScenePart>(solids.size)
                val positions = FloatArray(solids.sumOf { it.at.size / 9 * 9 })
                val tangents = FloatArray(positions.size / 3 * 4)
                var at = 0
                var box = Bounds.EMPTY
                for (s in solids) {
                    val n = s.at.size / 9 * 3
                    if (n == 0) continue
                    val run = ModelFrame.renderPositions(DoubleArray(n * 3) { s.at[it] / 1000.0 })
                    run.copyInto(positions, at * 3)
                    for (t in 0 until n / 3) {
                        val q = TangentFrames.fromNormal(ModelFrame.triangleNormal(run, t))
                        for (v in 0 until 3) q.copyInto(tangents, (at + t * 3 + v) * 4)
                    }
                    for (v in 0 until n) box = box.union(Bounds.around(Vec3(run[v * 3].toDouble(), run[v * 3 + 1].toDouble(), run[v * 3 + 2].toDouble())))
                    parts += ScenePart(GeometryPart.of(s.part), s.part, s.material, at, n)
                    at += n
                }
                if (at == 0) return@mapNotNull null
                val whole = SceneObject(id, was?.kind ?: "wall", was?.levelId, positions, tangents, parts, box, at / 3, null)
                val h = cut(id) ?: was?.ends
                when {
                    h == null || box.max.y <= h -> whole
                    box.min.y >= h -> null
                    else -> AtticStory.under(whole, h)
                }
            }
            return LiveHouse(scene, made, p.moved.filter { it.by.size == 3 }.associate { it.id to ModelFrame.point(it.by[0] / 1000.0, it.by[1] / 1000.0, it.by[2] / 1000.0) }, p.hidden.toSet(), carried, gone)
        }
    }
}
