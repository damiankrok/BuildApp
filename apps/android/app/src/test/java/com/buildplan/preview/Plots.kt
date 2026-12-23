package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.ModelScene
import kotlin.math.*
import kotlin.random.Random

/** Plots for the tests of whatever stands on one: the shapes an owner can draw. */
internal object Plots {
    /** Where the side that looks [way] (0 right, 1 front, 2 left, 3 rear) of a rectangle is, whatever was done to the others. */
    fun step(line: FenceLine, p: Plot, side: Int, share: Double, by: Double): Plot {
        val cut = line.addCorner(p, side, p.length(side) * share)
        return line.move(cut.plot, cut.index, by)
    }

    /** Every wall of the house a panel of the fence, the smallest there is. */
    fun tight(line: FenceLine) = line.decode("CUSTOM|0|0|0|0")

    /** Two corners of the rectangle pulled: no side in line with the house but one. */
    fun trapezium(line: FenceLine): Plot {
        val p = line.preset()
        val a = line.moveCorner(p, 1, p.corner(1) + Vec3(5.0, 0.0, 3.5)).plot
        return line.moveCorner(a, 2, a.corner(2) + Vec3(-1.5, 0.0, 7.0)).plot.let { line.moveCorner(it, 0, it.corner(0) + Vec3(3.0, 0.0, -2.0)).plot }
    }

    /** Nearly a triangle: the two front corners almost one, far out. */
    fun triangle(line: FenceLine): Plot {
        val p = line.preset()
        val out = line.facts.box
        val w = out.size.x; val d = out.size.z
        val ring = listOf(Vec3(out.max.x + w * 0.9 + 3, 0.0, out.min.z - 2.5), Vec3(out.center.x + 1.0, 0.0, out.max.z + d * 1.1 + 6), Vec3(out.center.x - 1.0, 0.0, out.max.z + d * 1.1 + 6), Vec3(out.min.x - w * 0.9 - 3, 0.0, out.min.z - 2.5))
        return Plot.of(ring).let { if (line.limit(it, p) == null) it else line.around(ring, p)?.let(Plot::of) ?: trapezium(line) }
    }

    /** A corner drawn out to [degrees]. */
    fun sharp(line: FenceLine, degrees: Double): Plot {
        var p = line.preset()
        for (k in 1..80) { val q = line.moveCorner(p, 1, line.preset().corner(1) + Vec3(0.7, 0.0, 1.0).normalized() * (k * 0.5)).plot; if (q.angle(1) < degrees) break; p = q }
        return p
    }

    /** Long and narrow, the house near the road: as far back as a fence may stand. */
    fun long(line: FenceLine) = line.moveCorner(line.moveSide(line.preset(), 3, 60.0).plot, 1, line.preset().corner(1) + Vec3(-1.0, 0.0, 2.0)).plot

    /** Many plots an owner could reach by touch, one after another. */
    fun edits(scene: ModelScene, seed: Int, steps: Int = 40): Sequence<Plot> = sequence {
        val line = FenceLine(scene)
        val r = Random(seed)
        var p = line.preset(if (seed % 6 == 5) PlotShape.ROUND else PlotShape.RECTANGLE)
        fun far(v: Double) = r.nextDouble(-v, v)
        repeat(steps) {
            val n = p.sides
            val i = r.nextInt(n)
            p = when (r.nextInt(9)) {
                0, 1 -> line.addCorner(p, i, r.nextDouble() * if (p.round) p.width else p.length(i)).plot
                2, 3, 4 -> if (p.round) line.move(p, i, far(6.0)) else line.moveCorner(p, i, p.corner(i) + Vec3(far(9.0), 0.0, far(9.0))).plot
                5, 6 -> line.move(p, i, far(9.0))
                7 -> line.removeCorner(p, i).plot
                else -> line.moveOpening(p, r.nextBoolean(), if (r.nextInt(4) == 0) null else if (p.round) PlotOpening(0, far(3.0)) else PlotOpening(i, r.nextDouble() * p.length(i))).plot
            }
            yield(p)
        }
    }
}
