package com.buildplan.preview.render

import com.buildplan.preview.scene.GeometryPart

/**
 * v3.55.9: the draw order of the model's glass, which Filament cannot sort by itself. Blended renderables are sorted
 * back to front by the centre of their bounding boxes; a balcony's glass railing and the glazing of the wall behind
 * it have centres that swap as the camera turns, so the two blended over each other in alternating orders — the
 * railing flickered and showed the window "through" itself (OWNER, APK 1370).
 *
 * A railing's infill always stands on the outside of the wall whose glazing it guards (a balcony, a terrace, a
 * stair's edge), so from every view outside the house it is in front of that glazing: it is drawn after every pane.
 * Read from the part, never from the object's kind. Within a renderable, the `translucent` material draws back faces
 * before front faces (`twoPassesTwoSides`), so a pane — a thin closed box — never blends its far face over its near one.
 */
object GlassOrder {
    /** Filament's default renderable priority: panes, rooms and markers stay where they were. */
    const val DEFAULT = 4

    /** A railing's glass: after every pane, before the ink and the grid (6, 7). */
    const val RAILING = 5

    fun priorityOf(parts: Collection<GeometryPart>): Int = if (GeometryPart.RAILING_INFILL in parts) RAILING else DEFAULT
}
