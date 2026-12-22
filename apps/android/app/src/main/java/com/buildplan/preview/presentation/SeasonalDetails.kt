package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.*

/** The guard round the opening of a stair: display geometry only, kept with the slab it stands on. */
internal class SeasonalDetails(scene: ModelScene) {
    val guards = mutableMapOf<String, MutableList<Vec3>>()

    init {
        val slabs = scene.objects.filter { o -> o.parts.any { it.part == GeometryPart.SLAB } }
        for (obj in scene.objects) {
            var stairs = Bounds.EMPTY
            var landing = Bounds.EMPTY
            val v = obj.positions
            fun point(i: Int) = Vec3(v[3*i].toDouble(), v[3*i+1].toDouble(), v[3*i+2].toDouble())
            for (p in obj.parts) if (p.part == GeometryPart.STAIR_STEP) for (i in p.first until p.first + p.count step 3) {
                val a = point(i)
                val b = point(i+1)
                val c = point(i+2)
                val n = (b-a) cross (c-a)
                if (n.y <= 0.38 * n.length) continue
                val tread = Bounds.around(a).union(Bounds.around(b)).union(Bounds.around(c))
                stairs = stairs.union(tread)
                if (landing.isEmpty || a.y > landing.max.y + 0.025) landing = tread
                else if (abs(a.y - landing.max.y) < 0.025) landing = landing.union(tread)
            }
            if (!stairs.isEmpty && stairs.size.y > 0.7) {
                val floor = slabs.filter {
                    abs(it.bounds.max.y - stairs.max.y) < 0.42 &&
                        stairs.center.x in it.bounds.min.x..it.bounds.max.x &&
                        stairs.center.z in it.bounds.min.z..it.bounds.max.z
                }.minByOrNull { abs(it.bounds.max.y - stairs.max.y) } ?: continue
                rail(scene, floor, stairs, landing)
            }
        }
    }

    private fun rail(scene: ModelScene, slab: SceneObject, box: Bounds, landing: Bounds) {
        val y = slab.bounds.max.y + 0.024
        val x0 = box.min.x - 0.05
        val x1 = box.max.x + 0.05
        val z0 = box.min.z - 0.05
        val z1 = box.max.z + 0.05
        val corners = listOf(Vec3(x0,y,z0), Vec3(x1,y,z0), Vec3(x1,y,z1), Vec3(x0,y,z1))
        val end = landing.center
        val exit = listOf(end.z-z0, x1-end.x, z1-end.z, end.x-x0).withIndex().minBy { it.value }.index
        val walls = scene.objects.filter { it.kind == "wall" && it.bounds.min.y < y+0.65 && it.bounds.max.y > y+0.65 }
        val points = guards.getOrPut(slab.id) { mutableListOf() }
        for (i in corners.indices) {
            val a = corners[i]
            val span = corners[(i+1)%4] - a
            val count = ceil(span.length / 0.15).toInt().coerceIn(1,150)
            val axis = span.normalized()
            val middle = (end-a) dot axis
            val opening = max(0.52, if (i%2 == 0) landing.size.x/2 else landing.size.z/2)
            var last: Vec3? = null
            for (j in 0..count) {
                val p = a + span*(j.toDouble()/count)
                val blocked = walls.any {
                    p.x in it.bounds.min.x-0.045..it.bounds.max.x+0.045 && p.z in it.bounds.min.z-0.045..it.bounds.max.z+0.045
                }
                if (blocked || i == exit && abs(j*span.length/count - middle) < opening) {
                    last = null
                    continue
                }
                Garden.post(points,p,if (last == null || j%7 == 0) 0.047 else 0.022,1.02)
                if (last != null) {
                    val up = Vec3.UP * 1.02
                    Garden.beam(points,last+up,p+up,0.065,0.058)
                }
                last = p
            }
        }
    }
}
