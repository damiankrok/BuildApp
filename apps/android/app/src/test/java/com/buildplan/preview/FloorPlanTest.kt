package com.buildplan.preview

import com.buildplan.preview.costs.CostPlan
import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.PlanHit
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.costs.RegionName
import com.buildplan.preview.costs.RoomTable
import org.junit.Test

class FloorPlanDumpTest {
    private val shipped = TestScenes.index.filter { it.showcase != null }.map { it.key }

    @Test
    fun dump() {
        for (key in shipped) {
            val scene = TestScenes.scene(key)
            val plans = FloorPlans.of(scene)
            val table = RoomTable.of(TestScenes.index.first { it.key == key }.roomTable)
            val plan = CostPlan.of(plans, table)
            println("== $key table=${table?.rooms?.size}")
            for (s in plans) {
                println("  level ${s.levelId} ${s.levelLabel} key=${plan.storeyKeyOf(s.levelId)} regions=${s.regions.size} walls=${s.walls.size} ext=${s.exteriorWalls.size} loops=${s.walls.sumOf { it.loops.size }} windows=${s.windows.size} bounds=${s.bounds}")
                for (r in plan.regionsOn(s.levelId)) {
                    val fact = scene.objectById(r.id)?.metadata?.facts?.firstOrNull { it.label == "Floor area" }?.value
                    println("    ${r.id} area=${"%.2f".format(r.region.areaM2)} fact=$fact perim=${"%.2f".format(r.region.perimeterM)} usage=${r.region.usage} -> ${r.name} hitSelf=${s.hit(r.region.labelAt, 0.3)}")
                }
            }
        }
    }
}

private fun unused(p: PlanPoint, h: PlanHit?, n: RegionName?) = Unit
