package com.buildplan.preview.ui.edit

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.buildplan.preview.R
import com.buildplan.preview.edit.EditParam
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.ui.LocalOwnerNames
import com.buildplan.preview.ui.elementTitle

/**
 * The Polish word for every code the engine speaks (`packages/editing/src/vocabulary.json`), `edit_<group>_<code>` in
 * `edit_house.xml`. `HouseEditWordsTest` keeps the three together. A code this build does not know has no word: the
 * screen leaves it out or says it plainly, and never fails on it.
 */
internal object EditWords {
    /** Whether [sheet] stands for the whole flat side of the house and not for the thing it was asked of: a part can be cut out of it. */
    fun isSurface(sheet: EditSheet): Boolean = sheet.actions.any { it.code == "PART" } && sheet.outline.isNotEmpty()

    val kinds: Map<String, Int> = mapOf(
        "FACADE" to R.string.edit_kinds_FACADE,
        "WALL" to R.string.edit_kinds_WALL,
        "PARTITION" to R.string.edit_kinds_PARTITION,
        "OPENING" to R.string.edit_kinds_OPENING,
        "WINDOW" to R.string.edit_kinds_WINDOW,
        "DOOR" to R.string.edit_kinds_DOOR,
        "GARAGE_DOOR" to R.string.edit_kinds_GARAGE_DOOR,
        "PASSAGE" to R.string.edit_kinds_PASSAGE,
        "ROOFLIGHT" to R.string.edit_kinds_ROOFLIGHT,
        "ROOF" to R.string.edit_kinds_ROOF,
        "FRONT" to R.string.edit_kinds_FRONT,
        "ROOF_PLANE" to R.string.edit_kinds_ROOF_PLANE,
        "DORMER" to R.string.edit_kinds_DORMER,
        "CHIMNEY" to R.string.edit_kinds_CHIMNEY,
        "SLAB" to R.string.edit_kinds_SLAB,
        "ROOM" to R.string.edit_kinds_ROOM,
        "LEVEL" to R.string.edit_kinds_LEVEL,
        "BALCONY" to R.string.edit_kinds_BALCONY,
        "TERRACE" to R.string.edit_kinds_TERRACE,
        "PLATFORM" to R.string.edit_kinds_PLATFORM,
        "STEPS" to R.string.edit_kinds_STEPS,
        "STAIR" to R.string.edit_kinds_STAIR,
        "RAILING" to R.string.edit_kinds_RAILING,
        "COLUMN" to R.string.edit_kinds_COLUMN,
        "BEAM" to R.string.edit_kinds_BEAM,
        "TIMBER_FRAME" to R.string.edit_kinds_TIMBER_FRAME,
        "GABLE_FRAME" to R.string.edit_kinds_GABLE_FRAME,
        "FRAME_LEG" to R.string.edit_kinds_FRAME_LEG,
        "WALL_PANEL" to R.string.edit_kinds_WALL_PANEL,
        "SURFACE_REGION" to R.string.edit_kinds_SURFACE_REGION,
        "OTHER" to R.string.edit_kinds_OTHER,
    )

    val groups: Map<String, Int> = mapOf(
        "SIZE" to R.string.edit_groups_SIZE,
        "PLACE" to R.string.edit_groups_PLACE,
        "SHAPE" to R.string.edit_groups_SHAPE,
        "MODULE" to R.string.edit_groups_MODULE,
        "LOOK" to R.string.edit_groups_LOOK,
    )

    val params: Map<String, Int> = mapOf(
        "length" to R.string.edit_params_length,
        "area" to R.string.edit_params_area,
        "width" to R.string.edit_params_width,
        "depth" to R.string.edit_params_depth,
        "height" to R.string.edit_params_height,
        "thickness" to R.string.edit_params_thickness,
        "sill" to R.string.edit_params_sill,
        "offset" to R.string.edit_params_offset,
        "offsetStart" to R.string.edit_params_offsetStart,
        "offsetEnd" to R.string.edit_params_offsetEnd,
        "offsetBottom" to R.string.edit_params_offsetBottom,
        "offsetTop" to R.string.edit_params_offsetTop,
        "slide" to R.string.edit_params_slide,
        "across" to R.string.edit_params_across,
        "push" to R.string.edit_params_push,
        "x" to R.string.edit_params_x,
        "z" to R.string.edit_params_z,
        "elevation" to R.string.edit_params_elevation,
        "pitch" to R.string.edit_params_pitch,
        "eaveHeight" to R.string.edit_params_eaveHeight,
        "ridgeHeight" to R.string.edit_params_ridgeHeight,
        "ridgeOffset" to R.string.edit_params_ridgeOffset,
        "overhang" to R.string.edit_params_overhang,
        "overhangMinX" to R.string.edit_params_overhangMinX,
        "overhangMaxX" to R.string.edit_params_overhangMaxX,
        "overhangMinZ" to R.string.edit_params_overhangMinZ,
        "overhangMaxZ" to R.string.edit_params_overhangMaxZ,
        "edgeMinX" to R.string.edit_params_edgeMinX,
        "edgeMaxX" to R.string.edit_params_edgeMaxX,
        "edgeMinZ" to R.string.edit_params_edgeMinZ,
        "edgeMaxZ" to R.string.edit_params_edgeMaxZ,
        "rotation" to R.string.edit_params_rotation,
        "spacing" to R.string.edit_params_spacing,
        "count" to R.string.edit_params_count,
        "panes" to R.string.edit_params_panes,
        "module" to R.string.edit_params_module,
        "operation" to R.string.edit_params_operation,
        "openSide" to R.string.edit_params_openSide,
        "transom" to R.string.edit_params_transom,
        "headShape" to R.string.edit_params_headShape,
        "windowShape" to R.string.edit_params_windowShape,
        "leanX" to R.string.edit_params_leanX,
        "leanZ" to R.string.edit_params_leanZ,
        "lean" to R.string.edit_params_lean,
        "corner1Out" to R.string.edit_params_corner1Out,
        "corner2Out" to R.string.edit_params_corner2Out,
        "corner1Along" to R.string.edit_params_corner1Along,
        "corner1Up" to R.string.edit_params_corner1Up,
        "corner2Along" to R.string.edit_params_corner2Along,
        "corner2Up" to R.string.edit_params_corner2Up,
        "corner3Along" to R.string.edit_params_corner3Along,
        "corner3Up" to R.string.edit_params_corner3Up,
        "corner3Out" to R.string.edit_params_corner3Out,
        "corner4Along" to R.string.edit_params_corner4Along,
        "corner4Up" to R.string.edit_params_corner4Up,
        "corner4Out" to R.string.edit_params_corner4Out,
        "corner5Along" to R.string.edit_params_corner5Along,
        "corner5Up" to R.string.edit_params_corner5Up,
        "corner5Out" to R.string.edit_params_corner5Out,
        "corner6Along" to R.string.edit_params_corner6Along,
        "corner6Up" to R.string.edit_params_corner6Up,
        "corner6Out" to R.string.edit_params_corner6Out,
        "corner7Along" to R.string.edit_params_corner7Along,
        "corner7Up" to R.string.edit_params_corner7Up,
        "corner7Out" to R.string.edit_params_corner7Out,
        "corner8Along" to R.string.edit_params_corner8Along,
        "corner8Up" to R.string.edit_params_corner8Up,
        "corner8Out" to R.string.edit_params_corner8Out,
        "edge1" to R.string.edit_params_edge1,
        "edge2" to R.string.edit_params_edge2,
        "edge3" to R.string.edit_params_edge3,
        "edge4" to R.string.edit_params_edge4,
        "edge5" to R.string.edit_params_edge5,
        "edge6" to R.string.edit_params_edge6,
        "edge7" to R.string.edit_params_edge7,
        "edge8" to R.string.edit_params_edge8,
        "roofShape" to R.string.edit_params_roofShape,
        "front" to R.string.edit_params_front,
        "eaves" to R.string.edit_params_eaves,
        "zoneShape" to R.string.edit_params_zoneShape,
        "joint" to R.string.edit_params_joint,
        "legs" to R.string.edit_params_legs,
        "rounding" to R.string.edit_params_rounding,
        "footLeft" to R.string.edit_params_footLeft,
        "footRight" to R.string.edit_params_footRight,
        "section" to R.string.edit_params_section,
        "railing" to R.string.edit_params_railing,
        "boardWidth" to R.string.edit_params_boardWidth,
        "boardGap" to R.string.edit_params_boardGap,
        "boardDirection" to R.string.edit_params_boardDirection,
        "steps" to R.string.edit_params_steps,
        "colour" to R.string.edit_params_colour,
        "finish" to R.string.edit_params_finish,
        "frameColour" to R.string.edit_params_frameColour,
        "scope" to R.string.edit_params_scope,
        "distanceStart" to R.string.edit_params_distanceStart,
        "distanceEnd" to R.string.edit_params_distanceEnd,
        "distanceOpening" to R.string.edit_params_distanceOpening,
        "distanceMinX" to R.string.edit_params_distanceMinX,
        "distanceMaxX" to R.string.edit_params_distanceMaxX,
        "distanceMinZ" to R.string.edit_params_distanceMinZ,
        "distanceMaxZ" to R.string.edit_params_distanceMaxZ,
    )

    /** By "param.option". */
    val options: Map<String, Int> = mapOf(
        "module.WINDOW_FIXED" to R.string.edit_options_module_WINDOW_FIXED,
        "module.WINDOW_SASH" to R.string.edit_options_module_WINDOW_SASH,
        "module.BALCONY_DOOR" to R.string.edit_options_module_BALCONY_DOOR,
        "module.SLIDING_HS" to R.string.edit_options_module_SLIDING_HS,
        "module.ENTRANCE_DOOR" to R.string.edit_options_module_ENTRANCE_DOOR,
        "module.INTERIOR_DOOR" to R.string.edit_options_module_INTERIOR_DOOR,
        "module.GARAGE_SECTIONAL" to R.string.edit_options_module_GARAGE_SECTIONAL,
        "module.ROOFLIGHT" to R.string.edit_options_module_ROOFLIGHT,
        "openSide.LEFT" to R.string.edit_options_openSide_LEFT,
        "openSide.RIGHT" to R.string.edit_options_openSide_RIGHT,
        "headShape.FLAT" to R.string.edit_options_headShape_FLAT,
        "headShape.RAKED" to R.string.edit_options_headShape_RAKED,
        "headShape.TRIANGLE" to R.string.edit_options_headShape_TRIANGLE,
        "windowShape.RECTANGLE" to R.string.edit_options_windowShape_RECTANGLE,
        "windowShape.TRIANGLE" to R.string.edit_options_windowShape_TRIANGLE,
        "windowShape.TRIANGLE_LEFT" to R.string.edit_options_windowShape_TRIANGLE_LEFT,
        "windowShape.TRIANGLE_RIGHT" to R.string.edit_options_windowShape_TRIANGLE_RIGHT,
        "windowShape.TRAPEZOID" to R.string.edit_options_windowShape_TRAPEZOID,
        "windowShape.HOUSE" to R.string.edit_options_windowShape_HOUSE,
        "windowShape.OCTAGON" to R.string.edit_options_windowShape_OCTAGON,
        "windowShape.FREE" to R.string.edit_options_windowShape_FREE,
        "joint.FREE" to R.string.edit_options_joint_FREE,
        "joint.ROOF" to R.string.edit_options_joint_ROOF,
        "joint.FRAME" to R.string.edit_options_joint_FRAME,
        "joint.WALL" to R.string.edit_options_joint_WALL,
        "joint.BEAM" to R.string.edit_options_joint_BEAM,
        "joint.SLAB" to R.string.edit_options_joint_SLAB,
        "legs.BOTH" to R.string.edit_options_legs_BOTH,
        "legs.LEFT" to R.string.edit_options_legs_LEFT,
        "legs.RIGHT" to R.string.edit_options_legs_RIGHT,
        "legs.NONE" to R.string.edit_options_legs_NONE,
        "front.PLAIN" to R.string.edit_options_front_PLAIN,
        "front.FRAME" to R.string.edit_options_front_FRAME,
        "front.DEEP_FRAME" to R.string.edit_options_front_DEEP_FRAME,
        "front.RAKES" to R.string.edit_options_front_RAKES,
        "front.PORTAL" to R.string.edit_options_front_PORTAL,
        "front.PILLARS" to R.string.edit_options_front_PILLARS,
        "eaves.FLUSH" to R.string.edit_options_eaves_FLUSH,
        "eaves.OPEN" to R.string.edit_options_eaves_OPEN,
        "eaves.SOFFIT" to R.string.edit_options_eaves_SOFFIT,
        "roofShape.GABLE" to R.string.edit_options_roofShape_GABLE,
        "roofShape.SHED" to R.string.edit_options_roofShape_SHED,
        "roofShape.FLAT" to R.string.edit_options_roofShape_FLAT,
        "roofShape.HIP" to R.string.edit_options_roofShape_HIP,
        "section.SQUARE" to R.string.edit_options_section_SQUARE,
        "section.ROUND" to R.string.edit_options_section_ROUND,
        "railing.NONE" to R.string.edit_options_railing_NONE,
        "railing.GLASS" to R.string.edit_options_railing_GLASS,
        "railing.BARS" to R.string.edit_options_railing_BARS,
        "boardDirection.ALONG_X" to R.string.edit_options_boardDirection_ALONG_X,
        "boardDirection.ALONG_Z" to R.string.edit_options_boardDirection_ALONG_Z,
        "finish.RENDER" to R.string.edit_options_finish_RENDER,
        "finish.TIMBER_VERTICAL" to R.string.edit_options_finish_TIMBER_VERTICAL,
        "finish.TIMBER_HORIZONTAL" to R.string.edit_options_finish_TIMBER_HORIZONTAL,
        "finish.BRICK" to R.string.edit_options_finish_BRICK,
        "finish.STONE" to R.string.edit_options_finish_STONE,
        "finish.CONCRETE" to R.string.edit_options_finish_CONCRETE,
        "finish.DECK_BOARDS" to R.string.edit_options_finish_DECK_BOARDS,
        "finish.PAVING" to R.string.edit_options_finish_PAVING,
        "finish.TILE_FLAT" to R.string.edit_options_finish_TILE_FLAT,
        "finish.TILE_PROFILED" to R.string.edit_options_finish_TILE_PROFILED,
        "finish.STANDING_SEAM" to R.string.edit_options_finish_STANDING_SEAM,
        "finish.MEMBRANE" to R.string.edit_options_finish_MEMBRANE,
        "finish.METAL" to R.string.edit_options_finish_METAL,
        "operation.FIXED" to R.string.edit_options_operation_FIXED,
        "operation.TURN" to R.string.edit_options_operation_TURN,
        "operation.TILT" to R.string.edit_options_operation_TILT,
        "operation.TURN_TILT" to R.string.edit_options_operation_TURN_TILT,
        "operation.SLIDING" to R.string.edit_options_operation_SLIDING,
        "operation.CENTRE_PIVOT" to R.string.edit_options_operation_CENTRE_PIVOT,
        "operation.TOP_HUNG" to R.string.edit_options_operation_TOP_HUNG,
        "scope.THIS" to R.string.edit_options_scope_THIS,
        "scope.FACADE" to R.string.edit_options_scope_FACADE,
        "scope.HOUSE" to R.string.edit_options_scope_HOUSE,
        "scope.PLANE" to R.string.edit_options_scope_PLANE,
        "scope.SIDE" to R.string.edit_options_scope_SIDE,
        "scope.ALL" to R.string.edit_options_scope_ALL,
        "zoneShape.RECT" to R.string.edit_options_zoneShape_RECT,
        "zoneShape.BAND" to R.string.edit_options_zoneShape_BAND,
        "zoneShape.COLUMN" to R.string.edit_options_zoneShape_COLUMN,
        "zoneShape.ARCH" to R.string.edit_options_zoneShape_ARCH,
        "zoneShape.TRIANGLE" to R.string.edit_options_zoneShape_TRIANGLE,
        "zoneShape.SLANT" to R.string.edit_options_zoneShape_SLANT,
        "zoneShape.OVAL" to R.string.edit_options_zoneShape_OVAL,
    )

    val guides: Map<String, Int> = mapOf(
        "WALL_LINE" to R.string.edit_guides_WALL_LINE,
        "WALL_FACE" to R.string.edit_guides_WALL_FACE,
        "OPENING_EDGE" to R.string.edit_guides_OPENING_EDGE,
        "ROOF_EDGE" to R.string.edit_guides_ROOF_EDGE,
        "SLAB_EDGE" to R.string.edit_guides_SLAB_EDGE,
        "CENTRE" to R.string.edit_guides_CENTRE,
        "SYMMETRIC" to R.string.edit_guides_SYMMETRIC,
        "EQUAL_SPACING" to R.string.edit_guides_EQUAL_SPACING,
        "SAME_HEIGHT" to R.string.edit_guides_SAME_HEIGHT,
        "SAME_SIZE" to R.string.edit_guides_SAME_SIZE,
        "RIGHT_ANGLE" to R.string.edit_guides_RIGHT_ANGLE,
    )

    val additions: Map<String, Int> = mapOf(
        "WALL" to R.string.edit_additions_WALL,
        "PARTITION" to R.string.edit_additions_PARTITION,
        "WINDOW" to R.string.edit_additions_WINDOW,
        "BALCONY_DOOR" to R.string.edit_additions_BALCONY_DOOR,
        "DOOR" to R.string.edit_additions_DOOR,
        "GARAGE_DOOR" to R.string.edit_additions_GARAGE_DOOR,
        "PASSAGE" to R.string.edit_additions_PASSAGE,
        "ROOFLIGHT" to R.string.edit_additions_ROOFLIGHT,
        "DORMER" to R.string.edit_additions_DORMER,
        "CHIMNEY" to R.string.edit_additions_CHIMNEY,
        "BALCONY" to R.string.edit_additions_BALCONY,
        "TERRACE" to R.string.edit_additions_TERRACE,
        "PLATFORM" to R.string.edit_additions_PLATFORM,
        "STEPS" to R.string.edit_additions_STEPS,
        "RAILING" to R.string.edit_additions_RAILING,
        "SCREEN" to R.string.edit_additions_SCREEN,
        "COLUMN" to R.string.edit_additions_COLUMN,
        "BEAM" to R.string.edit_additions_BEAM,
        "PERGOLA" to R.string.edit_additions_PERGOLA,
        "TIMBER_FRAME" to R.string.edit_additions_TIMBER_FRAME,
        "CANOPY" to R.string.edit_additions_CANOPY,
        "ROOF" to R.string.edit_additions_ROOF,
        "FACADE_ZONE" to R.string.edit_additions_FACADE_ZONE,
        "ROOM" to R.string.edit_additions_ROOM,
    )

    val actions: Map<String, Int> = mapOf(
        "REMOVE" to R.string.edit_actions_REMOVE,
        "DUPLICATE" to R.string.edit_actions_DUPLICATE,
        "SPLIT" to R.string.edit_actions_SPLIT,
        "MIRROR" to R.string.edit_actions_MIRROR,
        "PART" to R.string.edit_actions_PART,
        "PAIR" to R.string.edit_actions_PAIR,
    )

    val refusals: Map<String, Int> = mapOf(
        "UNKNOWN_TARGET" to R.string.edit_refusals_UNKNOWN_TARGET,
        "NOT_EDITABLE" to R.string.edit_refusals_NOT_EDITABLE,
        "OUT_OF_RANGE" to R.string.edit_refusals_OUT_OF_RANGE,
        "NO_ROOM" to R.string.edit_refusals_NO_ROOM,
        "OVERLAPS" to R.string.edit_refusals_OVERLAPS,
        "TOO_SMALL" to R.string.edit_refusals_TOO_SMALL,
        "OUTSIDE_HOST" to R.string.edit_refusals_OUTSIDE_HOST,
        "WALLS_WOULD_CROSS" to R.string.edit_refusals_WALLS_WOULD_CROSS,
        "ROOF_WOULD_BREAK" to R.string.edit_refusals_ROOF_WOULD_BREAK,
        "HOLDS_OTHERS" to R.string.edit_refusals_HOLDS_OTHERS,
        "UNSUPPORTED_SHAPE" to R.string.edit_refusals_UNSUPPORTED_SHAPE,
        "NOT_ALIKE" to R.string.edit_refusals_NOT_ALIKE,
        "INVALID_MODEL" to R.string.edit_refusals_INVALID_MODEL,
        "NOTHING_CHANGED" to R.string.edit_refusals_NOTHING_CHANGED,
        "INTERNAL" to R.string.edit_refusals_INTERNAL,
    )

    val notices: Map<String, Int> = mapOf(
        "ROOF_SIMPLIFIED" to R.string.edit_notices_ROOF_SIMPLIFIED,
        "SKETCH_LEFT_OUT" to R.string.edit_notices_SKETCH_LEFT_OUT,
        "OPENINGS_MOVED" to R.string.edit_notices_OPENINGS_MOVED,
        "OPENINGS_REMOVED" to R.string.edit_notices_OPENINGS_REMOVED,
        "ROOF_FOLLOWED" to R.string.edit_notices_ROOF_FOLLOWED,
        "ROOMS_CHANGED" to R.string.edit_notices_ROOMS_CHANGED,
        "SLAB_FOLLOWED" to R.string.edit_notices_SLAB_FOLLOWED,
        "PARTITIONS_FOLLOWED" to R.string.edit_notices_PARTITIONS_FOLLOWED,
        "SNAPPED" to R.string.edit_notices_SNAPPED,
        "VALUE_LIMITED" to R.string.edit_notices_VALUE_LIMITED,
        "FINISH_RESET" to R.string.edit_notices_FINISH_RESET,
        "ROOF_NOT_CLOSED" to R.string.edit_notices_ROOF_NOT_CLOSED,
        "EDITS_SKIPPED" to R.string.edit_notices_EDITS_SKIPPED,
    )

    val changes: Map<String, Int> = mapOf(
        "ADDED" to R.string.edit_changes_ADDED,
        "REMOVED" to R.string.edit_changes_REMOVED,
        "CHANGED" to R.string.edit_changes_CHANGED,
    )

    /** What a designer has to look at after such changes. */
    val checks: Map<String, Int> = mapOf(
        "FOOTPRINT" to R.string.edit_checks_FOOTPRINT,
        "LOAD_BEARING" to R.string.edit_checks_LOAD_BEARING,
        "LINTEL" to R.string.edit_checks_LINTEL,
        "ROOF" to R.string.edit_checks_ROOF,
        "HEIGHT" to R.string.edit_checks_HEIGHT,
        "STAIRS" to R.string.edit_checks_STAIRS,
        "CHIMNEY" to R.string.edit_checks_CHIMNEY,
    )

    /** The same number on another kind of thing: "kind.param". */
    val on: Map<String, Int> = mapOf(
        "WINDOW.sill" to R.string.house_edit_window_sill,
        "ROOF.slide" to R.string.house_edit_roof_slide,
        "DORMER.push" to R.string.house_edit_roof_push,
        "ROOFLIGHT.push" to R.string.house_edit_roof_push,
        "DORMER.offset" to R.string.house_edit_roof_offset,
        "ROOFLIGHT.offset" to R.string.house_edit_roof_offset,
        "FRAME_LEG.depth" to R.string.edit_params_length,
        "FRAME_LEG.footLeft" to R.string.house_edit_foot,
        "FRAME_LEG.footRight" to R.string.house_edit_foot,
        "TERRACE.slide" to R.string.edit_params_x, "TERRACE.across" to R.string.edit_params_z,
        "BALCONY.slide" to R.string.edit_params_x, "BALCONY.across" to R.string.edit_params_z,
        "PLATFORM.slide" to R.string.edit_params_x, "PLATFORM.across" to R.string.edit_params_z,
    )

    /** An unknown code as words, better than nothing: "someNewSize" and "SOME_NEW" both read as text. */
    fun plain(code: String): String = code.replace(Regex("([a-z])([A-Z])"), "$1 $2").replace('_', ' ').lowercase().replaceFirstChar { it.uppercaseChar() }
}

@Composable
internal fun word(@StringRes res: Int?, code: String): String = if (res != null) stringResource(res) else EditWords.plain(code)

/** [kind]: on what; a place on a roof is said otherwise than one in a wall. */
@Composable
internal fun paramWord(key: String, kind: String? = null): String = word(EditWords.on["$kind.$key"] ?: EditWords.params[key], key)

@Composable
internal fun optionWord(param: String, option: String): String = option.substringBefore(':').let { word(EditWords.options["$param.$it"], it) }

@Composable
internal fun additionWord(code: String): String = word(EditWords.additions[code], code)

/** What a parameter is now, in words. */
@Composable
internal fun valueWord(p: EditParam): String = when (p.type) {
    "CHOICE" -> p.word?.let { optionWord(p.key, it) } ?: stringResource(R.string.house_edit_unknown)
    "TOGGLE" -> stringResource(if (p.on == true) R.string.house_edit_yes else R.string.house_edit_no)
    "COLOUR" -> p.word ?: stringResource(R.string.house_edit_unknown)
    else -> p.number?.let { EditNumbers.say(p.type, it) } ?: stringResource(R.string.house_edit_unknown)
}

/** What [id] is called: the owner's own name, what the engine says it is, or what the picture knows of it. */
@Composable
internal fun thingWord(id: String, sheet: EditSheet?, scene: ModelScene): String {
    LocalOwnerNames.current[id]?.let { return it }
    if (id.startsWith(EditPick.FACE)) return stringResource(R.string.edit_kinds_FACADE)
    val o = scene.objectById(id)
    val known = sheet?.takeIf { it.target == id }
    // 1436: in „Materiały” a pillar, a band and a balcony's front are the wall they are painted with.
    if (known != null && EditWords.isSurface(known)) return stringResource(R.string.edit_kinds_FACADE)
    scene.levels.firstOrNull { it.id == id }?.let { l ->
        return com.buildplan.preview.ui.ElementWords.storey(l.label, l.index)?.let { com.buildplan.preview.ui.storeyText(it) } ?: stringResource(R.string.edit_kinds_LEVEL)
    }
    if (known == null || known.kind == "WALL" || known.kind == "OTHER") o?.let { return elementTitle(it) }
    if (known?.kind == "ROOM") known.name?.takeIf { it.isNotBlank() }?.let { return it }
    return EditWords.kinds[known?.kind]?.let { stringResource(it) } ?: o?.let { elementTitle(it) } ?: stringResource(R.string.edit_kinds_OTHER)
}

/** The word to say, or null when it is a notice nobody has words for. */
@Composable
internal fun saidWord(w: EditWord): String? = when (w) {
    is EditWord.Refused -> {
        val why = stringResource(EditWords.refusals[w.refusal.code] ?: R.string.house_edit_failed)
        w.refusal.limit?.let { stringResource(R.string.house_edit_limit, why, EditNumbers.say(w.type, it)) } ?: why
    }
    is EditWord.Told -> EditWords.notices[w.notice.code]?.let { stringResource(it) }
    EditWord.Removed -> stringResource(R.string.house_edit_removed)
    EditWord.Restored -> stringResource(R.string.house_edit_restored)
    EditWord.Failed -> stringResource(R.string.house_edit_failed)
    EditWord.NotEditable -> stringResource(R.string.house_edit_not_editable)
    is EditWord.Paired -> stringResource(if (w.on) R.string.house_edit_paired else R.string.house_edit_unpaired)
    is EditWord.Magnet -> stringResource(if (w.on) R.string.house_edit_magnet_on else R.string.house_edit_magnet_off)
    is EditWord.Frame -> stringResource(if (w.local) R.string.house_edit_gizmo_local else R.string.house_edit_gizmo_world)
    EditWord.NothingHere -> stringResource(R.string.house_edit_nothing_here)
}
