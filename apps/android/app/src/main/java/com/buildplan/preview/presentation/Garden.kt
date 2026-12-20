package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

/** Geometry stays batched by finish throughout construction, including the lights. */
internal class Garden private constructor(val spec: Plot, val scenery: Scenery, val exterior: ExteriorLighting) {
    val panels = ArrayList<Vec3>()
    val caps = ArrayList<Vec3>()
    val paving = ArrayList<Vec3>()
    val inlays = ArrayList<Vec3>()
    val gate = ArrayList<Vec3>()
    val posts = ArrayList<Vec3>()
    val panelSteps = ArrayList<FenceBuild.Section>()
    val capSteps = ArrayList<FenceBuild.Section>()
    val driveSteps = ArrayList<FenceBuild.Section>()
    val inlaySteps = ArrayList<FenceBuild.Section>()
    val gateSteps = ArrayList<FenceBuild.Section>()
    lateinit var postField: PostField
        private set
    var slide = Vec3(0.0, 0.0, 0.0)
        private set

    /** A circular fence has a concentric track. A single straight translation
     * would push the open gate through the boundary, off the edge of the lawn. */
    fun placeGate(u: Float, out: FloatArray) {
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

    private class Gap(val a: Vec3, val b: Vec3, val vehicle: Boolean)

    companion object {
        private val up = Vec3.UP
        fun build(scene: ModelScene, spec: Plot, base: Scenery? = Scenery.of(scene, spec)): Garden? {
            val result = Garden(spec, base ?: return null, ExteriorLighting.of(scene, base))
            result.layout(scene)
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
            fun clearRun(sign: Double): Double {
                var limit = spec.reach(centre.x-c.x,centre.z-c.z,across.x*sign,across.z*sign,inset)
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
            if (!car) return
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
            slide = dir * (direction * allowed)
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
            val w = scene.objects.filter { it.parts.any { part -> part.semanticGroup == SemanticGroup.GARAGE_DOOR } }
                .maxOfOrNull { max(it.bounds.size.x, it.bounds.size.z) } ?: 3.0
            opening(drive, (w / 2 + 0.22).coerceIn(1.55, 3.5), true)
        }
        scenery.path?.let { opening(it, 0.71, false) }
        for ((a,b) in anchors) gaps += Gap(a,b,false)
        val points = gaps.flatMap { listOf(it.a, it.b) }.toMutableList()
        if (!spec.round) {
            for (x in listOf(-spec.west + inset, spec.east - inset))
                for (z in listOf(-spec.rear + inset, spec.front - inset)) points += c + Vec3(x,0.0,z)
        } else if (points.isEmpty()) {
            points += c + spec.oval(0.0, inset)
            points += c + spec.oval(PI, inset)
        }
        points.sortBy(::angle)
        for (i in points.lastIndex downTo 1) if ((points[i]-points[i-1]).length < 0.002) points.removeAt(i)
        if (points.size>2 && (points.first()-points.last()).length<0.002) points.removeAt(points.lastIndex)
        for ((i, a) in points.withIndex()) {
            val b = points[(i + 1) % points.size]
            val sweep = (angle(b) - angle(a) + 2 * PI) % (2 * PI)
            val gap = gaps.firstOrNull { ((a-it.a).length<0.002 && (b-it.b).length<0.002 || (a-it.b).length<0.002 && (b-it.a).length<0.002) && sweep < PI }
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
