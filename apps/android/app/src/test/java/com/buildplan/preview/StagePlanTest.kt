package com.buildplan.preview

import com.buildplan.preview.presentation.StagePlan
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.SemanticGroup
import org.junit.Assert.*
import org.junit.Test

/** OWNER (1415): what stands out of the walls — the frames round the gables, the band over the garage — is reinforced concrete, not blocks. */
class StagePlanTest {
    @Test fun framesAndBandsAreCastAndWallsAreLaid() {
        for (key in listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "werbenach-v3630", "demo")) {
            val scene = TestScenes.scene(key)
            val plan = StagePlan(scene)
            for (o in scene.objects) for (p in o.parts) {
                val kind = plan.of(o, p)?.kind
                if (o.kind == "wall" && p.part == GeometryPart.WALL && plan.walls[o.id] != null) assertEquals("$key ${o.id}", StagePlan.Kind.WALL, kind)
                if (p.semanticGroup == SemanticGroup.FACADE_FRAME && p.part == GeometryPart.WALL_PANEL) assertEquals("$key ${o.id}", StagePlan.Kind.CAST, kind)
                if (p.part == GeometryPart.SLAB) assertEquals(StagePlan.Kind.CONCRETE, kind)
                if (p.part.isTranslucent) assertNull(kind)
            }
        }
        // The beam over the garage, its underside too; not the metal on it.
        val now = TestScenes.scene("marcowki-c-v35501")
        val beam = now.objects.single { it.id.endsWith(":beam") }
        assertTrue(beam.parts.size >= 2)
        for (p in beam.parts) assertEquals(StagePlan.Kind.CAST, StagePlan(now).of(beam, p)?.kind)
        val metal = now.objects.filter { it.id.startsWith(beam.id + ":coping") }
        assertTrue(metal.isNotEmpty())
        for (o in metal) for (p in o.parts) assertNull(StagePlan(now).of(o, p))
        // The whole band of an older house, though its model keeps it with the garage's flat roof.
        val scene = TestScenes.scene("marcowki-c-v35423")
        val plan = StagePlan(scene)
        val roof = scene.objects.single { it.kind == "roof" && it.parts.any { p -> p.semanticGroup == SemanticGroup.FLAT_ROOF } }
        val trim = roof.parts.filter { it.part == GeometryPart.ROOF_TRIM }
        assertTrue(trim.isNotEmpty())
        for (p in trim) assertEquals(StagePlan.Kind.CAST, plan.of(roof, p)?.kind)
        assertNull(plan.of(roof, roof.parts.first { it.semanticGroup == SemanticGroup.FLAT_ROOF }))
    }
}
