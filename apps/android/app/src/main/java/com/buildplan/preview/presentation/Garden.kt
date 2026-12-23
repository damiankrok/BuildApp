package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

/** Geometry stays batched by finish throughout construction, including the lights. */
internal class Garden private constructor(val spec: Plot, val scenery: Scenery, exterior: ExteriorLighting) {
    /** The lights. Those under the trees go with the trees, so an edited garden brings its own. */
    @Volatile var exterior = exterior
        private set
    /** Where something can stand on this plot. */
    lateinit var ground: PlantGround
        private set
    /** What grows here: the owner's garden, fitted to this plot, or the automatic planting. */
    @Volatile var plants = scenery.planting
        private set

    val panels = ArrayList<Vec3>()
    val caps = ArrayList<Vec3>()
    val paving = ArrayList<Vec3>()
    val inlays = ArrayList<Vec3>()
    val gate = ArrayList<Vec3>()
    /** The leaf in the opening of the footpath, closed. */
    val wicket = ArrayList<Vec3>()
    val posts = ArrayList<Vec3>()
    val panelSteps = ArrayList<FenceBuild.Section>()
    val capSteps = ArrayList<FenceBuild.Section>()
    val driveSteps = ArrayList<FenceBuild.Section>()
    val inlaySteps = ArrayList<FenceBuild.Section>()
    val gateSteps = ArrayList<FenceBuild.Section>()
    val wicketSteps = ArrayList<FenceBuild.Section>()
    private var hinge = Vec3.ZERO
    private var turn = 0.0
    /** The post the wicket hangs on, with the length of the leaf for a height: what it may sweep. */
    var swing: Vec3? = null
        private set
    lateinit var postField: PostField
        private set
    var slide = Vec3(0.0, 0.0, 0.0)
        private set

    /** Between two cuts there may be no run to slide along: the slats fold down to the threshold instead. */
    var folds = false
        private set

    /** Every batch ready for upload, assembly times included: nothing is left to work out on the main thread. */
    class Packed(lot: Garden) {
        private val run = FenceBuild(lot.posts.size, lot.gate.isNotEmpty() || lot.wicket.isNotEmpty())
        private fun mesh(points: List<Vec3>, steps: List<FenceBuild.Section>) =
            if (points.isEmpty()) null else PackedTriangles(points, run.attributes(points, steps))
        val panels = mesh(lot.panels, lot.panelSteps)
        val caps = mesh(lot.caps, lot.capSteps)
        val paving = mesh(lot.paving, lot.driveSteps)
        val inlays = mesh(lot.inlays, lot.inlaySteps)
        val gate = mesh(lot.gate, lot.gateSteps)
        val wicket = mesh(lot.wicket, lot.wicketSteps)
    }
    lateinit var packed: Packed
        private set
    /** The plot before the garden: bare earth, the pit and the foundations. */
    lateinit var site: BuildSite
        private set

    /** What happened to this ground, and the grass no mower reaches: null for a garden put together by hand. */
    var land: GroundMap? = null
        private set
    var fringe: Turf.Blades? = null
        private set

    /** The fence has risen once. Going back to this plot shows it standing, without the assembly wave. */
    var built = false

    /** A circular fence has a concentric track. A single straight translation
     * would push the open gate through the boundary, off the edge of the lawn. */
    fun placeGate(u: Float, out: FloatArray) {
        if (folds) {
            out[5] = 1f - FOLD * u
            out[13] = (scenery.groundY * FOLD * u).toFloat()
            return
        }
        if (!spec.round) {
            out[12] = slide.x.toFloat() * u
            out[14] = slide.z.toFloat() * u
            return
        }
        val theta = slideAngle * u
        val cs = cos(theta)
        val sn = sin(theta)
        val ratio = (spec.width/2-FenceLine.RIM)/(spec.depth/2-FenceLine.RIM)
        val x = scenery.centreX + spec.offsetX
        val z = scenery.centreZ + spec.offsetZ
        out[0] = cs.toFloat()
        out[2] = (sn/ratio).toFloat()
        out[8] = (-sn*ratio).toFloat()
        out[10] = cs.toFloat()
        out[12] = (x*(1-cs) + z*sn*ratio).toFloat()
        out[14] = (z*(1-cs) - x*sn/ratio).toFloat()
    }
    private var slideAngle = 0.0

    /** The wicket turns on its post, always into the plot: over the lawn, never over the rim of the island. */
    fun placeWicket(u: Float, out: FloatArray) {
        val cs = cos(turn * u)
        val sn = sin(turn * u)
        out[0] = cs.toFloat()
        out[2] = (-sn).toFloat()
        out[8] = sn.toFloat()
        out[10] = cs.toFloat()
        out[12] = (hinge.x - cs * hinge.x - sn * hinge.z).toFloat()
        out[14] = (hinge.z + sn * hinge.x - cs * hinge.z).toFloat()
    }

    /** Slats as on the car gate, between two stiles, with a lever on both faces. */
    private fun hang(a: Vec3, b: Vec3, along: Vec3) {
        val v = (b - a).normalized()
        val left = a + v * 0.085
        val right = b - v * 0.085
        if ((right - left).length < 0.35) return
        for (end in listOf(left, right)) beam(wicket, end + up * 0.70 - v * 0.022, end + up * 0.70 + v * 0.022, 0.05, 1.20)
        for (i in 0..8) beam(wicket, left + v * 0.022 + up * (0.17 + i * 0.133), right - v * 0.022 + up * (0.17 + i * 0.133), 0.034, 0.112)
        val lever = right + up * 0.98
        for (side in listOf(-1.0, 1.0)) {
            val out = along * (side * 0.055)
            beam(wicket, lever, lever + out, 0.022, 0.022)
            beam(wicket, lever + out + v * 0.011, lever + out - v * 0.13, 0.020, 0.024)
        }
        hinge = left
        swing = Vec3(left.x, (right - left).length, left.z)
        // The free end moves along (dz, -dx) as the leaf begins to turn.
        turn = if (v.z * -along.x - v.x * -along.z > 0) WICKET_TURN else -WICKET_TURN
        wicketSteps += FenceBuild.Section(wicket.size, left, FenceBuild.Kind.GATE, 0)
    }

    /** Another planting on the same lot: no lawn, fence or rock is touched. */
    fun plant(bed: PlantBed) { plants = bed }

    /** The lights under the trees as they stand now. */
    fun relight(scene: ModelScene) { exterior = ExteriorLighting.of(scene, scenery, plants) }

    private class Gap(val a: Vec3, val b: Vec3, val vehicle: Boolean)

    companion object {
        private val up = Vec3.UP
        private const val FOLD = 0.94f
        private const val WICKET_TURN = 96.0 * PI / 180
        fun build(scene: ModelScene, spec: Plot, base: Scenery? = Scenery.of(scene, spec), saved: PlantBed? = null): Garden? {
            val result = Garden(spec, base ?: return null, ExteriorLighting.of(scene, base))
            result.layout(scene)
            result.ground = PlantGround(scene, result)
            // What the owner planted, and what the automatic planting has left under a house that has grown, finds its place.
            (saved ?: base.planting.takeIf { scene.site != scene.bounds })?.let { result.plant(result.ground.settle(it)); result.relight(scene) }
            PlantShapes.warm(result.plants.plants)
            result.packed = Packed(result)
            result.scenery.items.forEach { item -> item.meshes.forEach { it.tangents } }
            GroundTextures.warm()
            result.land = GroundMap(scene, spec, base, result.posts, result.swing).also { result.fringe = Turf.fringe(it, base.groundY) }
            result.site = BuildSite.of(scene, spec, base)
            result.postField = PostField(spec, result.scenery.centreX, result.scenery.centreZ, result.posts)
            return result
        }

        /** Horizontal beam, centred vertically on its end points. */
        fun beam(out: MutableList<Vec3>, a: Vec3, b: Vec3, width: Double, height: Double) {
            if ((b - a).length < 0.001) return
            val v = ((b - a) cross up).normalized() * (width * 0.5)
            val h = up * (height * 0.5)
            fun face(p: Vec3, q: Vec3, r: Vec3, s: Vec3) {
                out.add(p); out.add(q); out.add(r); out.add(p); out.add(r); out.add(s)
            }
            val a0 = a - h - v
            val a1 = a - h + v
            val b0 = b - h - v
            val b1 = b - h + v
            val a2 = a + h - v
            val a3 = a + h + v
            val b2 = b + h - v
            val b3 = b + h + v
            face(a0,b0,b1,a1)
            face(a2,a3,b3,b2)
            face(a0,a2,b2,b0)
            face(a1,b1,b3,a3)
            face(a0,a1,a3,a2)
            face(b0,b2,b3,b1)
        }

        fun post(out: MutableList<Vec3>, foot: Vec3, width: Double, height: Double) {
            val axis = Vec3(width * 0.5, 0.0, 0.0)
            val middle = foot + up * (height * 0.5)
            beam(out, middle - axis, middle + axis, width, height)
        }
    }

    private fun layout(scene: ModelScene) {
        val c = Vec3(scenery.centreX, scenery.groundY, scenery.centreZ)
        val inset = FenceLine.RIM
        val rx = spec.width/2 - inset
        val rz = spec.depth/2 - inset
        fun angle(p: Vec3) = atan2((p.z-c.z-spec.offsetZ)/rz, (p.x-c.x-spec.offsetX)/rx)
        val gaps = mutableListOf<Gap>()
        val anchors = FenceLine(scene).anchors(spec,c.y)
        // The post axes of a straight sided plot, corner by corner. The oval is followed by its angle instead.
        val ring = if (spec.round) emptyList() else spec.outline(inset).map { c + it }
        /** The straight run of fence crossed at [p] by a lane in direction [along]. */
        fun runAt(p: Vec3, along: Vec3): Pair<Vec3, Vec3>? = ring.indices.map { ring[it] to ring[(it+1) % ring.size] }.firstOrNull { (a, b) ->
            val v = b - a
            val t = ((p - a) dot v) / v.length
            abs(v dot along) < 1e-6 && abs((p - a) dot along) < 0.002 && t > -0.002 && t < v.length + 0.002
        }
        fun opening(axis: PathAxis, widthWanted: Double, car: Boolean) {
            val along = Vec3(axis.dirX, 0.0, axis.dirZ)
            val across = Vec3(axis.acrossX, 0.0, axis.acrossZ)
            val start = Vec3(axis.startX, c.y, axis.startZ)
            fun end(side: Double): Vec3 {
                val p = start + across * side
                return p + along * spec.reach(p.x - c.x, p.z - c.z, axis.dirX, axis.dirZ, inset)
            }
            // The pier at a recessed garage may project all the way to the
            // boundary. Share its corner post instead of closing the driveway.
            val centre = end(0.0)
            val run = if (spec.round) null else runAt(centre, along) ?: return
            fun clearRun(sign: Double): Double {
                var limit = run?.let { (l, r) -> max(((l-centre) dot across)*sign, ((r-centre) dot across)*sign) } ?: 0.0
                for ((l,r) in anchors) {
                    if (abs((l-centre) dot along) > 0.002 || abs((r-centre) dot along) > 0.002) continue
                    val x = ((l-centre) dot across)*sign
                    val y = ((r-centre) dot across)*sign
                    if (max(x,y) > 0) limit = min(limit,min(x,y))
                }
                return limit
            }
            val left = if (spec.round) Double.POSITIVE_INFINITY else clearRun(-1.0)
            val right = if (spec.round) Double.POSITIVE_INFINITY else clearRun(1.0)
            val half = minOf(widthWanted,left,right)
            if (half < 0.26) return
            val a = end(-half)
            val b = end(half)
            if ((a-start) dot along < 0.20 || (b-start) dot along < 0.20) return
            if (gaps.any { ((it.a + it.b - a - b) * 0.5).length < half + (it.b - it.a).length / 2 + 0.25 }) return
            gaps += Gap(a, b, car)
            if (!car) {
                hang(a, b, along)
                return
            }
            val dir = (b - a).normalized()
            val midpoint = (a + b) * 0.5 - c
            val travel = (b-a).length + 0.17
            val footpath = scenery.path?.let { Vec3(it.startX, c.y, it.startZ) - start }
            val prefer = if (((footpath ?: midpoint) dot dir) > 0) -1.0 else 1.0
            val preferred = if (prefer > 0) right else left
            val opposite = if (prefer > 0) left else right
            val reverse = preferred < travel + half + 0.06 && opposite > preferred
            val direction = if (reverse) -prefer else prefer
            val rail = if (reverse) opposite else preferred
            val allowed = if (spec.round) travel else min(travel, max(0.0,rail-(b-a).length*0.5-0.06))
            folds = spec.irregular && allowed < travel * 0.8
            slide = if (folds) Vec3.ZERO else dir * (direction * allowed)
            if (spec.round) {
                val arc = angle(b) - angle(a)
                slideAngle = direction * atan2(sin(arc), cos(arc)) * (1.0 + 0.18/(b-a).length)
            }
            val track = ((a - b) cross up).normalized() * 0.14
            for (i in 0..8) {
                val lift = up * (0.17 + i * 0.133) + track
                beam(gate, a + lift, b + lift, 0.075, 0.112)
            }
            gateSteps += FenceBuild.Section(gate.size, a + track, FenceBuild.Kind.GATE, 0)
            // End each strip separately against the curved boundary. Leave the existing apron uncovered.
            val apron = scene.objects.filter { it.kind == "terrace" && it.hasGeometry }.maxOfOrNull {
                val box = it.bounds
                val inLane = if (along.z != 0.0) start.x in box.min.x..box.max.x else start.z in box.min.z..box.max.z
                val offset = (box.center - start) dot along
                val reach = abs(along.x) * box.size.x / 2 + abs(along.z) * box.size.z / 2
                if (inLane && offset - reach < 0.6 && offset + reach > 0) offset + reach else 0.0
            } ?: 0.0
            val width = (2 * half - 0.18) / 8
            for (lane in 0..7) {
                val side = (lane - 3.5) * width
                val length = (end(side) - start) dot along
                val count = ceil((length - apron) / 0.78).toInt().coerceIn(1, 60)
                val step = (length - apron) / count
                if (step < 0.055) continue
                val origin = start + across * side + up * 0.017
                for (i in 0 until count) {
                    val p = origin + along * (apron + step * i)
                    beam(paving, p + along * 0.006, p + along * (step - 0.006), width - 0.012, 0.034)
                    val startMs = 540 * i / count + 12 * abs(lane - 3)
                    val centre = p + along * (step * 0.5)
                    driveSteps += FenceBuild.Section(paving.size, centre, FenceBuild.Kind.PAVING, startMs)
                    if ((lane == 0 || lane == 7) && i % 2 == 0) {
                        val at = centre + up * 0.021
                        beam(inlays, at - along * 0.055, at + along * 0.055, 0.11, 0.012)
                        inlaySteps += FenceBuild.Section(inlays.size, centre, FenceBuild.Kind.PAVING, startMs)
                    }
                }
            }
        }
        Plot.driveway(scene, spec)?.let { drive ->
            opening(drive, Plot.drivewayHalf(scene), true)
        }
        scenery.path?.let { opening(it, 0.71, false) }
        for ((a,b) in anchors) gaps += Gap(a,b,false)
        // Every post is a place along the edge: an angle on the oval, metres from the first corner otherwise. An
        // irregular plot turns back on itself, so its posts cannot be put in order by their bearing.
        val corner = DoubleArray(ring.size + 1)
        for (i in ring.indices) corner[i+1] = corner[i] + (ring[(i+1) % ring.size] - ring[i]).length
        val period = if (spec.round) 2 * PI else corner.last()
        fun place(p: Vec3): Double {
            if (spec.round) return angle(p)
            var best = 0.0
            var off = Double.MAX_VALUE
            for (i in ring.indices) {
                val v = (ring[(i+1) % ring.size] - ring[i]).normalized()
                val t = ((p - ring[i]) dot v).coerceIn(0.0, corner[i+1] - corner[i])
                val d = (p - ring[i] - v*t).length
                if (d < off - 1e-9) { off = d; best = corner[i] + t }
            }
            return best % period
        }
        val points = gaps.flatMap { listOf(it.a, it.b) }.toMutableList()
        if (!spec.round) points += ring
        else if (points.isEmpty()) {
            points += c + spec.oval(0.0, inset)
            points += c + spec.oval(PI, inset)
        }
        points.sortBy(::place)
        for (i in points.lastIndex downTo 1) if ((points[i]-points[i-1]).length < 0.002) points.removeAt(i)
        if (points.size>2 && (points.first()-points.last()).length<0.002) points.removeAt(points.lastIndex)
        for ((i, a) in points.withIndex()) {
            val b = points[(i + 1) % points.size]
            val sweep = (place(b) - place(a) + 2 * period) % period
            val gap = gaps.firstOrNull { ((a-it.a).length<0.002 && (b-it.b).length<0.002 || (a-it.b).length<0.002 && (b-it.a).length<0.002) && sweep < period/2 }
            val radius = max(rx,rz)
            val len = if (spec.round) radius * sweep else (b - a).length
            val n = if (gap != null) 1 else ceil(len / 2.45).toInt().coerceIn(1, 120)
            fun point(k: Int): Vec3 {
                val f = k.toDouble() / n
                if (!spec.round) return a + (b - a) * f
                val theta = angle(a) + f * sweep
                return c + spec.oval(theta, inset)
            }
            for (k in 0 until n) {
                val p = point(k)
                posts += p
                post(panels, p, 0.119, 1.29)
                post(caps, p + up * 1.29, 0.134, 0.075)
                post(panels, p + up * 1.365, 0.147, 0.035)
                val index = posts.lastIndex
                panelSteps += FenceBuild.Section(panels.size, p, FenceBuild.Kind.POST, index)
                capSteps += FenceBuild.Section(caps.size, p, FenceBuild.Kind.POST, index)
                if (gap != null) continue
                val q = point(k + 1)
                for (y in listOf(0.17,0.68,1.19)) beam(panels, p + up * y, q + up * y, 0.036, 0.042)
                val rods = ceil((q - p).length / 0.18).toInt()
                for (j in 1 until rods) post(panels, p + (q - p) * (j.toDouble()/rods) + up * 0.11, 0.018, 1.115)
                panelSteps += FenceBuild.Section(panels.size, p, FenceBuild.Kind.SPAN, index)
            }
        }
    }
}
