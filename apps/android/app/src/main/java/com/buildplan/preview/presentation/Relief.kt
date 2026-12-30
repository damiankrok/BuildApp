package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * OWNER (1423): "możliwość zmiany wysokości punktów działki … jest płasko pod domem, a bok zmienię, że opada i jest
 * skarpa, lub możliwość dodania terenu poza działką i zmiany też tak ukształtowania terenu. Za punkt złapie i się zmieni."
 *
 * What the owner has said about the lie of the land, as a part of the [Plot]: the places taken hold of and how high the
 * ground is there, metres above the level the house stands on, and how far the land goes on past the fence. A place on
 * a corner of the fence, or straight out from it on the edge of the land beyond, belongs to that corner ([Plot.knots],
 * [Plot.outer]); any other is a hump or a hollow of its own. [Terrain] makes the ground of it.
 */
internal data class Relief(
    val points: List<Vec3> = emptyList(), val beyond: Double = 0.0,
    /** What was filled up and taken away by hand (OWNER, 1434). */
    val sculpt: Sculpt = Sculpt.NONE,
    /** The ground lies as the land does, with its gentle swells and all that was set here; false: a lawn levelled like a table, whatever was set is kept for later. */
    val uneven: Boolean = true,
) {
    val level get() = points.isEmpty() && sculpt.empty

    fun find(at: Vec3): Vec3? = points.firstOrNull { hypot(it.x - at.x, it.z - at.z) < SAME }

    /** With the ground [y] metres high at [at]; a corner back at the level of the house is not written down. */
    fun set(at: Vec3, y: Double, keep: Boolean): Relief {
        val v = Vec3(Plot.grid(at.x), Plot.grid(y), Plot.grid(at.z))
        val rest = points.filterNot { hypot(it.x - at.x, it.z - at.z) < SAME }
        return copy(points = if (keep || y != 0.0) rest + v else rest)
    }

    fun without(at: Vec3) = copy(points = points.filterNot { hypot(it.x - at.x, it.z - at.z) < SAME })

    /** The same land under another fence: a height at a corner goes where the corner goes, the others stay in their place. */
    fun follow(from: Plot, to: Plot): Relief {
        if (points.isEmpty()) return this
        val target = to.copy(relief = this)
        val old = from.copy(relief = this)
        val moved = ArrayList<Vec3>()
        for (p in points) {
            var i = old.knots.indexOfFirst { hypot(it.x - p.x, it.z - p.z) < SAME }
            val outer = i < 0
            if (outer) i = old.knots.indices.firstOrNull { k -> old.outer(k).let { hypot(it.x - p.x, it.z - p.z) < SAME } } ?: -1
            val at = when {
                i < 0 -> p.takeIf { target.land.inside(p.x, p.z, 0.3) }
                old.knots.size == target.knots.size -> if (outer) target.outer(i) else target.knots[i]
                else -> {
                    // A corner has come or gone: the others are where they were.
                    val q = old.knots[i]
                    target.knots.indices.minByOrNull { hypot(target.knots[it].x - q.x, target.knots[it].z - q.z) }
                        ?.takeIf { hypot(target.knots[it].x - q.x, target.knots[it].z - q.z) < 0.02 }?.let { if (outer) target.outer(it) else target.knots[it] }
                }
            } ?: continue
            if (moved.none { hypot(it.x - at.x, it.z - at.z) < SAME }) moved += Vec3(Plot.grid(at.x), p.y, Plot.grid(at.z))
        }
        return copy(points = moved)
    }

    fun encode() = (listOf("$beyond") + points.map { "${it.x},${it.z},${it.y}" } + listOfNotNull(if (sculpt.empty) null else SCULPTED + sculpt.encode(), if (uneven) null else TABLE)).joinToString(";")

    companion object {
        val FLAT = Relief()
        /** Two places this near are one. */
        const val SAME = 0.03
        /** The furthest the land goes on past the fence, and the highest and lowest it can be, metres. */
        const val FURTHEST = 12.0
        const val HIGHEST = 5.0
        const val MOST = 60
        private const val SCULPTED = "s"
        private const val TABLE = "t"

        fun decode(text: String): Relief? {
            val fields = text.split(';')
            fun number(t: String) = t.toDoubleOrNull()?.takeIf { it.isFinite() }
            val beyond = number(fields[0])?.coerceIn(0.0, FURTHEST) ?: return null
            val points = fields.drop(1).filterNot { it.startsWith(SCULPTED) || it == TABLE }.take(MOST).map { f ->
                val v = f.split(',').map { number(it) ?: return null }
                if (v.size != 3 || kotlin.math.abs(v[0]) > 1000 || kotlin.math.abs(v[1]) > 1000) return null
                Vec3(v[0], v[2].coerceIn(-HIGHEST, HIGHEST), v[1])
            }
            val sculpt = fields.firstOrNull { it.startsWith(SCULPTED) }?.let { Sculpt.decode(it.drop(1)) ?: return null } ?: Sculpt.NONE
            return Relief(points, beyond, sculpt, TABLE !in fields)
        }
    }
}
