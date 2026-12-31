package com.buildplan.preview.presentation

import com.buildplan.preview.scene.SemanticGroup
import com.buildplan.preview.scene.FacadeBands
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart

/** What the renderer has to know to draw a house unfinished, found once per scene off the UI thread. */
internal class StagePlan(scene: ModelScene) {
    val walls: Map<String, WallFrame> = WallFrame.all(scene)
    private val hosts = WallFrame.hosts(scene, walls)
    /** The wall each opening's reveals belong to, by the opening's id. */
    val reveals: Map<String, String> = hosts.mapValues { it.value.id }
    val finishes: FinishMap? = FinishMap.of(scene)

    /** [CAST]: reinforced concrete out of doors — what stands out of the walls: the frames round the gables, a band or a beam over a garage, a balcony. */
    enum class Kind(val code: Float) { WALL(0f), CONCRETE(1f), REVEAL(3f), CAST(4f) }

    /** A band over a wall that the model keeps with a flat roof: it goes up with the wall it stands on. */
    private val bands = FacadeBands.owners(scene)

    class Surface(val kind: Kind, val frame: WallFrame?)

    /** How [part] of [obj] is built, or null for a part that keeps the look's own surface whatever the stage. */
    fun of(obj: SceneObject, part: ScenePart): Surface? {
        if (part.part in CONCRETE) return Surface(Kind.CONCRETE, null)
        // Nobody lays blocks into the air: what stands out of the walls is cast.
        if (part.part == GeometryPart.BALCONY || part.part == GeometryPart.WALL_PANEL && part.semanticGroup == SemanticGroup.FACADE_FRAME ||
            part.isFacadeBeam || bands[obj.id]?.containsKey(obj.parts.indexOf(part)) == true) return Surface(Kind.CAST, null)
        if (part.part !in MASONRY) return null
        walls[obj.id]?.let { return Surface(if (part.part == GeometryPart.WALL_REVEAL) Kind.REVEAL else Kind.WALL, it) }
        return hosts[obj.id]?.let { Surface(Kind.REVEAL, it) }
    }

    private companion object {
        val MASONRY = setOf(GeometryPart.WALL, GeometryPart.WALL_REVEAL, GeometryPart.WALL_PANEL)
        val CONCRETE = setOf(GeometryPart.SLAB, GeometryPart.STAIR_STEP)
    }
}
