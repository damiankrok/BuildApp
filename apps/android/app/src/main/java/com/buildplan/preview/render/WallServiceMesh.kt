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

/** One depth-tested copper mesh per visited storey. Short pipe and cable ends share the same draw call. */
internal fun buildWallServices(engine: Engine, material: Material, runs: List<WallRun>): StaticSurface {
    val sides = 8
    val count = runs.sumOf { (if (it.pipe) 18 else 9) * sides }
    val positions = FloatArray(count * 3)
    val tangents = FloatArray(count * 4)
    var at = 0
    var bounds = Bounds.EMPTY
    fun triangle(a: Vec3, b: Vec3, c: Vec3) {
        val q = TangentFrames.fromNormal(((b - a) cross (c - a)).normalized())
        for (p in arrayOf(a, b, c)) {
            positions[at * 3] = p.x.toFloat()
            positions[at * 3 + 1] = p.y.toFloat()
            positions[at * 3 + 2] = p.z.toFloat()
            q.copyInto(tangents, at * 4)
            bounds = bounds.union(Bounds.around(p))
            at++
        }
    }
    fun quad(a: Vec3, b: Vec3, c: Vec3, d: Vec3) {
        triangle(a, b, c)
        triangle(a, c, d)
    }
    for (run in runs) {
        val axis = (run.end - run.start).normalized()
        val u = (axis cross Vec3(0.0, 0.0, 1.0)).normalized()
        val v = axis cross u
        fun radial(i: Int) = (u * cos(2 * PI * i / sides) + v * sin(2 * PI * i / sides)) * run.radius
        for (i in 0 until sides) {
            val a = radial(i)
            val b = radial(i + 1)
            val tip = run.end
            quad(run.start + a, run.start + b, tip + b, tip + a)
            if (run.pipe) {
                val innerA = a * 0.72
                val innerB = b * 0.72
                quad(tip + a, tip + b, tip + innerB, tip + innerA)
                quad(tip + innerA, tip + innerB, run.start + innerB, run.start + innerA)
            } else {
                triangle(tip, tip + a, tip + b)
            }
        }
    }
    val vb = ModelEntities.buildVertexBuffer(engine, positions, tangents, count)
    val ib = ModelEntities.buildIndexBuffer(engine, count)
    val instance = material.createInstance()
    instance.setParameter("baseColor", 0.43f, 0.17f, 0.075f, 1f)
    instance.setParameter("roughness", 0.56f)
    instance.setParameter("metallic", 0.35f)
    instance.setParameter("reflectance", 0.4f)
    val entity = EntityManager.get().create()
    RenderableManager.Builder(1)
        .boundingBox(ModelEntities.boxOf(bounds.padded(0.01)))
        .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, count)
        .material(0, instance).castShadows(false).receiveShadows(true).build(engine, entity)
    return StaticSurface(entity, vb, ib, instance)
}
