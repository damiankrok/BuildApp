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

/** One depth-tested copper mesh per visited storey. The lower half is embedded in the wall. */
internal fun buildWallServices(engine: Engine, material: Material, runs: List<WallRun>): StaticSurface {
    val sides = 4
    val count = runs.size * 3 * sides * 6 // a tube and two short sleeves
    val positions = FloatArray(count * 3)
    val tangents = FloatArray(count * 4)
    var at = 0
    var bounds = Bounds.EMPTY
    for (run in runs) {
        val delta = run.end - run.start
        val across = delta.normalized() cross run.normal
        fun sleeve(from: Double, to: Double, radius: Double) {
            val a = run.start + delta * from
            val b = run.start + delta * to
            for (i in 0 until sides) {
                fun radial(k: Int) = across * cos(PI * k / sides) + run.normal * sin(PI * k / sides)
                val n = radial(i)
                val m = radial(i + 1)
                val q = TangentFrames.fromNormal((n + m).normalized())
                val v = n * radius
                val w = m * radius
                for (p in arrayOf(a + v, b + v, b + w, a + v, b + w, a + w)) {
                    positions[at * 3] = p.x.toFloat()
                    positions[at * 3 + 1] = p.y.toFloat()
                    positions[at * 3 + 2] = p.z.toFloat()
                    q.copyInto(tangents, at * 4)
                    bounds = bounds.union(Bounds.around(p))
                    at++
                }
            }
        }
        sleeve(0.0, 1.0, run.radius)
        val width = (0.055 / delta.length).coerceAtMost(0.07)
        sleeve(0.2, 0.2 + width, run.radius * 1.30)
        sleeve(0.8 - width, 0.8, run.radius * 1.30)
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
