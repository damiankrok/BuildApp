package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import kotlin.math.*

/**
 * Diffuse light baked once on the worker that prepares the model. Each facade is one continuous
 * world-space plane, including areas where two different storeys or claddings meet.
 * RG = front gable and balcony, BA = rear gable and balcony. Linear, never sRGB.
 */
internal class FacadeLightmap private constructor(
    val bounds: Bounds, val rgba: ByteArray, val receivers: Map<String, List<Int>>,
    val frontZ: Float, val rearZ: Float,
) {
    companion object {
        const val WIDTH = 128
        const val HEIGHT = 96

        fun bake(scene: ModelScene, plan: ExteriorLighting): FacadeLightmap? {
            if (plan.strips.isEmpty()) return null
            val b = scene.bounds
            if (b.size.x < 0.1 || b.size.y < 0.1) return null
            val out = ByteArray(WIDTH * HEIGHT * 4)
            val walls = mutableMapOf<String, List<Int>>()
            val depth = FloatArray(2)
            for (face in 0..1) {
                val front = face == 0
                val side = if (front) 1 else -1
                val gables = plan.gables.filter { it.circuit == if (front) Circuit.FRONT_GABLE else Circuit.REAR_GABLE }
                val balconies = plan.balconies.filter { it.circuit == if (front) Circuit.FRONT_BALCONY else Circuit.REAR_BALCONY }
                val cladding = gables.firstOrNull()?.let { scene.objectById(it.owner)?.bounds }
                val soffit = balconies.firstOrNull()?.let { scene.objectById(it.owner)?.bounds }
                val z = when {
                    cladding != null -> if (front) cladding.max.z else cladding.min.z
                    soffit != null -> if (front) soffit.min.z else soffit.max.z
                    else -> continue
                }
                depth[face] = z.toFloat()
                for (o in scene.objects) {
                    if (!o.hasGeometry || o.bounds.min.z > z + 0.45 || o.bounds.max.z < z - 0.45) continue
                    val parts = o.parts.indices.filter { i ->
                        when (o.parts[i].part) {
                            GeometryPart.WALL, GeometryPart.WALL_REVEAL, GeometryPart.SURFACE_REGION,
                            GeometryPart.WINDOW_FRAME, GeometryPart.DOOR_FRAME, GeometryPart.DOOR_LEAF,
                            GeometryPart.DOOR_PANEL, GeometryPart.SLAB, GeometryPart.WALL_PANEL -> true
                            else -> false
                        }
                    }
                    if (parts.isNotEmpty()) walls[o.id] = parts
                }
                for (bar in balconies) {
                    integrate(out, b, bar.strip, z, side, face * 2 + 1, emptyList())
                }
                for (gable in gables) for (strip in gable.strips) {
                    integrate(out, b, strip, z, side, face * 2, balconies)
                }
            }
            return FacadeLightmap(b, out, walls, depth[0], depth[1])
        }

        /** Quadrature over the actual length of a line emitter. Each ray has an inverse square
         * term and two cosines. The projecting slab blocks only the samples behind its footprint.
         * The extended source therefore casts a penumbra beside the balcony. */
        private fun integrate(
            out: ByteArray, b: Bounds, strip: Strip, z: Double, side: Int,
            channel: Int, blockers: List<BalconyWash>,
        ) {
            val a = strip.start
            val d = strip.end - a
            val distance = (a.z - z) * side
            if (distance < 0.08 || d.length < 0.1) return
            val count = ceil(d.length / 0.18).toInt().coerceIn(8, 48)
            val step = d.length / count
            val normalX = d.y / d.length
            val normalY = d.x / d.length
            val source = channel % 2 == 0
            val dx = b.size.x / WIDTH
            val dy = b.size.y / HEIGHT
            for (iy in 0 until HEIGHT) {
                val y = b.min.y + (iy + 0.5) * dy
                if (y > max(a.y, strip.end.y) + 0.4) break
                for (ix in 0 until WIDTH) {
                    val x = b.min.x + (ix + 0.5) * dx
                    val cosLength = 0.81 * ((x - a.x) * normalX + (a.y - y) * normalY) + 0.58 * distance
                    if (cosLength <= 0.0) continue
                    var flux = 0.0
                    samples@ for (sample in 0 until count) {
                        val t = (sample + 0.5) / count
                        val ux = a.x + t * d.x - x
                        val uy = a.y + t * d.y - y
                        val r2 = ux * ux + uy * uy + distance * distance
                        for (i in blockers.indices) {
                            val slab = blockers[i].strip
                            val h = slab.start.y + 0.035
                            if (y >= h || y + uy <= h) continue
                            val fraction = (h - y) / uy
                            val hit = x + ux * fraction
                            if (hit in slab.start.x - 0.11..slab.end.x + 0.11 &&
                                distance * fraction < 2 * abs(slab.start.z - z)) continue@samples
                        }
                        flux += 1.0 / (r2 * r2)
                    }
                    val energy = flux * step * cosLength * distance
                    val index = 4 * (iy * WIDTH + ix) + channel
                    val old = (out[index].toInt() and 255) / 255.0
                    val combined = 1.0 - (1.0 - old) * exp(-energy * if (source) 1.25 else 0.65)
                    out[index] = (combined * 255).roundToInt().coerceIn(0, 255).toByte()
                }
            }
        }
    }
}
