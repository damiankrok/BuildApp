package com.buildplan.preview.render

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.WallRun
import com.buildplan.preview.scene.TangentFrames
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Material
import com.google.android.filament.RenderableManager
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class ServiceFinish(val r: Float, val g: Float, val b: Float, val metal: Float) {
    STEEL(0.20f, 0.17f, 0.14f, 0.65f),
    RUBBER(0.040f, 0.047f, 0.050f, 0f),
    RED(0.36f, 0.038f, 0.026f, 0f),
    BLUE(0.035f, 0.105f, 0.22f, 0f),
    COPPER(0.58f, 0.25f, 0.085f, 0.6f)
}

/** Consistently wound rings with uneven cuts at the mouth, in model coordinates. */
internal fun serviceGeometry(runs: List<WallRun>): Map<ServiceFinish, List<Vec3>> {
    val batches = mutableMapOf<ServiceFinish, MutableList<Vec3>>()
    for (run in runs) {
        // Keep the foot seated in the wall and enlarge the exposed silhouette for the overhead camera.
        fun displayPoint(point: Vec3): Vec3 {
            val offset = point - run.start
            val exposed = (offset.y - 0.055).coerceAtLeast(0.0)
            val width = 1.0 + 4.0 * (exposed / 0.09).coerceIn(0.0, 1.0)
            return run.start + Vec3(offset.x * width, offset.y + exposed * 1.15, offset.z * width)
        }
        fun tube(path: List<Vec3>, radius: Double, finish: ServiceFinish, hollow: Boolean = false, torn: Boolean = false, flared: Boolean = false) {
            val points = batches.getOrPut(finish) { mutableListOf() }
            val sides = if (hollow || torn) 8 else 5
            val rings = path.mapIndexed { i, center ->
                val axis = (path[minOf(i + 1, path.lastIndex)] - path[maxOf(i - 1, 0)]).normalized()
                val u = (axis cross Vec3(0.0, 0.0, 1.0)).normalized()
                val v = axis cross u
                List(sides) { k ->
                    val angle = 2 * PI * k / sides
                    val cut = if (torn && i == path.lastIndex) radius * (k % 3 - 1) * 0.55 else 0.0
                    val lip = if (flared && i >= path.size - 2) 1.28 else 1.0
                    displayPoint(center + (u * cos(angle) + v * sin(angle)) * (radius * lip) + axis * cut)
                }
            }
            fun bridge(a: List<Vec3>, b: List<Vec3>) {
                for (i in a.indices) {
                    val j = (i + 1) % sides
                    points.addAll(listOf(a[i], a[j], b[j], a[i], b[j], b[i]))
                }
            }
            for (i in 1 until rings.size) bridge(rings[i - 1], rings[i])
            val top = rings.last()
            if (hollow) {
                val center = displayPoint(path.last())
                val inside = top.map { center + (it - center) * 0.72 }
                bridge(top, inside)
                bridge(inside, inside.map { it - (center - displayPoint(path[path.lastIndex - 1])).normalized() * (radius * 5.0) })
            } else {
                for (i in top.indices) points.addAll(listOf(displayPoint(path.last()), top[i], top[(i + 1) % sides]))
            }
        }
        val delta = run.end - run.start
        val angle = Math.floorMod(run.seed, 360) * PI / 180
        val side = Vec3(cos(angle), 0.0, sin(angle))
        if (run.pipe) {
            val bend = if (run.seed % 3 == 0) 0.052 else 0.014
            val tip = run.end + side * bend
            val elbow = run.start + delta * 0.62
            val lastSegment = tip - elbow
            tube(listOf(run.start, elbow, elbow + lastSegment * 0.67, elbow + lastSegment * 0.72, tip),
                run.radius, ServiceFinish.STEEL, hollow = true, flared = true)
        } else {
            val neck = run.start + delta * 0.60 + side * 0.021
            val shoulder = run.start + delta * 0.35
            tube(listOf(run.start, shoulder, shoulder + (neck - shoulder) * 0.26, neck),
                run.radius, ServiceFinish.RUBBER, torn = true, flared = true)
            val colors = listOf(ServiceFinish.RED, ServiceFinish.BLUE, ServiceFinish.RUBBER)
            val count = 2 + Math.floorMod(run.seed, 2)
            for (i in 0 until count) {
                val theta = angle + 2 * PI * i / count
                val out = Vec3(cos(theta), 0.0, sin(theta))
                val root = neck + out * (run.radius * 0.46)
                val mid = root + delta * 0.16 + out * 0.009
                val tip = root + delta * (0.31 + i * 0.065) + out * (0.032 + i * 0.007)
                tube(listOf(root - Vec3(0.0, run.radius, 0.0), mid, tip), run.radius * 0.34, colors[i])
                tube(listOf(tip, tip + (tip - mid).normalized() * (0.012 + i * 0.004)), run.radius * 0.21, ServiceFinish.COPPER)
            }
        }
    }
    return batches
}

/** Batch by finish across the whole floor. Reused until the scene is released. */
internal fun buildWallServices(engine: Engine, material: Material, runs: List<WallRun>): List<StaticSurface> =
    serviceGeometry(runs).map { (finish, points) ->
        staticTriangles(engine, material, points, finish.r, finish.g, finish.b, finish.metal)
    }

/** Non-pickable decoration, batched by finish. The caller owns the buffers and material instance. */
internal fun staticTriangles(
    engine: Engine, material: Material, points: List<Vec3>, r: Float, g: Float, b: Float, metal: Float,
    glow: FloatArray? = null, placement: FloatArray? = null,
): StaticSurface {
    val count = points.size
    val positions = FloatArray(count * 3)
    val tangents = FloatArray(count * 4)
    var bounds = Bounds.EMPTY
    for (i in points.indices step 3) {
        val q = TangentFrames.fromNormal(((points[i + 1] - points[i]) cross (points[i + 2] - points[i])).normalized())
        for (j in i until i + 3) {
            val p = points[j]
            positions[j * 3] = p.x.toFloat()
            positions[j * 3 + 1] = p.y.toFloat()
            positions[j * 3 + 2] = p.z.toFloat()
            q.copyInto(tangents, j * 4)
            bounds = bounds.union(Bounds.around(p))
        }
    }
    val vb = ModelEntities.buildVertexBuffer(engine, positions, tangents, count, placement = placement)
    val ib = ModelEntities.buildIndexBuffer(engine, count)
    val instance = material.createInstance()
    instance.setParameter("baseColor", r, g, b, 1f)
    instance.setParameter("roughness", 0.56f)
    instance.setParameter("metallic", metal)
    instance.setParameter("reflectance", 0.4f)
    if (glow != null) instance.setParameter("emissive", glow[0], glow[1], glow[2])
    val entity = EntityManager.get().create()
    RenderableManager.Builder(1).lightChannel(1, true)
        .boundingBox(ModelEntities.boxOf(bounds.padded(0.01)))
        .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, count)
        .material(0, instance).castShadows(false).receiveShadows(true).build(engine, entity)
    return StaticSurface(entity, vb, ib, instance)
}
