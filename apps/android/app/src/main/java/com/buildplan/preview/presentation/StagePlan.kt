package com.buildplan.preview.presentation

import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart

/** What the renderer has to know to draw a house unfinished, found once per scene off the UI thread. */
internal class StagePlan(scene: ModelScene) {
    val walls: Map<String, WallFrame> = WallFrame.all(scene)
    private val hosts = WallFrame.hosts(scene, walls)
    val finishes: FinishMap? = FinishMap.of(scene)

    enum class Kind(val code: Float) { WALL(0f), CONCRETE(1f), REVEAL(3f) }

    class Surface(val kind: Kind, val frame: WallFrame?)

    /** How [part] of [obj] is built, or null for a part that keeps the look's own surface whatever the stage. */
    fun of(obj: SceneObject, part: ScenePart): Surface? {
        if (part.part in CONCRETE) return Surface(Kind.CONCRETE, null)
        if (part.part !in MASONRY) return null
        walls[obj.id]?.let { return Surface(if (part.part == GeometryPart.WALL_REVEAL) Kind.REVEAL else Kind.WALL, it) }
        return hosts[obj.id]?.let { Surface(Kind.REVEAL, it) }
    }

    private companion object {
        val MASONRY = setOf(GeometryPart.WALL, GeometryPart.WALL_REVEAL, GeometryPart.WALL_PANEL)
        val CONCRETE = setOf(GeometryPart.SLAB, GeometryPart.STAIR_STEP, GeometryPart.BALCONY)
    }
}
