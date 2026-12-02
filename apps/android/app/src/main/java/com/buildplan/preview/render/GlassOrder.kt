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
    /**
     * v3.57.1: markers (a room's floor zone, a stair placeholder, an unknown assembly) are drawn before every pane, so
     * a pane that writes depth never hides the zone behind it on some frames and not on others.
     */
    const val MARKER = 3

    /** Filament's default renderable priority: panes. */
    const val DEFAULT = 4

    /** A railing's glass: after every pane, before the ink and the grid (6, 7). */
    const val RAILING = 5

    fun priorityOf(parts: Collection<GeometryPart>): Int = when {
        GeometryPart.RAILING_INFILL in parts -> RAILING
        parts.any { writesDepth(it) } -> DEFAULT
        else -> MARKER
    }

    /**
     * v3.57.1 (OWNER, APK 1374: "przy ruszaniu modelu migają szyby"): whether a translucent part is glass that writes
     * depth. Two panes one behind the other were blended in whatever order their boxes' centres gave, and that order
     * changed as the model turned — each change a flicker. Writing depth, the pane nearest the eye hides the panes
     * behind it in either order: the picture no longer depends on the order. Markers stay depthless.
     */
    fun writesDepth(part: GeometryPart): Boolean =
        part == GeometryPart.WINDOW_GLASS || part == GeometryPart.DOOR_GLASS || part == GeometryPart.ROOFLIGHT_GLASS || part == GeometryPart.RAILING_INFILL

    /** How strongly a pane takes the sky's colour at a glancing angle (`translucent.mat`, `sheen.a`). */
    const val SHEEN = 0.75f
}
