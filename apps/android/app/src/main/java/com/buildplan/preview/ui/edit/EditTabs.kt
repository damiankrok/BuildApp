package com.buildplan.preview.ui.edit

import androidx.annotation.StringRes
import com.buildplan.preview.R
import com.buildplan.preview.edit.EditParam
import com.buildplan.preview.edit.EditSheet

/**
 * What an owner does to a thing, one word each: the word chosen on the glass says both what the arrows on the house do and
 * which numbers stand under it. Plain arithmetic: no Android, no drawing.
 */
internal enum class EditTab(@StringRes val word: Int, val mode: GizmoMode?) {
    MOVE(R.string.house_edit_mode_move, GizmoMode.MOVE),
    SIZE(R.string.edit_groups_SIZE, GizmoMode.SIZE),
    SHAPE(R.string.edit_groups_SHAPE, GizmoMode.SHAPE),
    TURN(R.string.house_edit_mode_turn, GizmoMode.TURN),
    LOOK(R.string.edit_groups_LOOK, null);

    companion object {
        private val TURNS = setOf("rotation", "lean", "leanX", "leanZ")

        /** "Longer on this side by": a size, wherever the engine puts it. */
        private val EDGES = setOf("offsetStart", "offsetEnd", "offsetTop", "offsetBottom")

        /** An edge that is dragged by its own handle needs no number beside the width or the length it changes. */
        private fun dragged(p: EditParam, sheet: EditSheet) = (p.key in EDGES || p.key.startsWith("edgeM")) &&
            // How far down a leg goes is no part of how wide it is (1441): its number stays.
            sheet.params.any { (if (p.key == "offsetTop" || p.key == "offsetBottom") it.key == "height" else it.key == "width" || it.key == "length") && !it.fixed } && sheet.handles.any { h -> h.axes.any { it.param == p.key } }

        /** Whatever the engine offers has its place: a group nobody has heard of is a matter of shape. */
        fun of(p: EditParam, sheet: EditSheet): EditTab = when {
            p.key in TURNS || sheet.handles.any { h -> h.shape == Gizmo.TURN && h.axes.any { it.param == p.key } } -> TURN
            p.group == "SIZE" || p.key in EDGES -> SIZE
            p.group == "PLACE" -> MOVE
            p.group == "LOOK" -> LOOK
            else -> SHAPE
        }

        /** The numbers and choices under [tab]: what can be changed first, what is only said last. */
        fun params(sheet: EditSheet, tab: EditTab): List<EditParam> = sheet.params
            // How far it is to the wall is said once: the place along the wall is the same number under another name.
            .filter { of(it, sheet) == tab && !dragged(it, sheet) && !(it.key == "offset" && sheet.params.any { d -> d.key == "distanceStart" }) && !(it.type == "CHOICE" && it.options.size < 2) }
            .sortedBy { p -> if (p.fixed) 1 else 0 }

        fun of(sheet: EditSheet, modes: Set<GizmoMode>): List<EditTab> = entries.filter { it.mode in modes || params(sheet, it).any { p -> !p.fixed } }
    }
}

/** A number that cannot be anything else here is only said. */
internal val EditParam.fixed: Boolean get() = min != null && max != null && max - min < 0.005

/** So many of [all] at once, a page at a time: nothing lies beyond the edge of the glass. */
internal fun <T> pagesOf(all: List<T>, whole: Int, page: Int): List<List<T>> = if (all.size <= whole) listOf(all) else all.chunked(page)

/** What can be put up, by what an owner calls it. [codes] of no kind known here come last, never lost. */
internal enum class AddKind(@StringRes val word: Int, val codes: List<String>) {
    OPENINGS(R.string.house_edit_add_openings, listOf("WINDOW", "DOOR", "BALCONY_DOOR", "GARAGE_DOOR", "PASSAGE", "ROOFLIGHT")),
    WALLS(R.string.house_edit_add_walls, listOf("WALL", "PARTITION", "SCREEN", "ROOM", "FACADE_ZONE")),
    ROOFS(R.string.house_edit_add_roofs, listOf("ROOF", "DORMER", "CANOPY", "CHIMNEY")),
    FLOORS(R.string.house_edit_add_floors, listOf("TERRACE", "BALCONY", "PLATFORM", "STEPS", "RAILING")),
    POSTS(R.string.house_edit_add_posts, listOf("COLUMN", "BEAM", "PERGOLA", "TIMBER_FRAME"));

    companion object {
        /** The pages of what is offered: [here] for the thing in hand by itself, then everything by its kind. */
        fun pages(here: List<String>, plot: List<String>, inHand: Boolean): List<Pair<Int?, List<String>>> {
            val all = (here + plot).distinct()
            if (all.size <= FEW) return listOf(null to all)
            val known = entries.map { k -> k.word to k.codes.filter { it in all } }.toMutableList()
            val odd = all.filter { c -> entries.none { c in it.codes } }
            if (odd.isNotEmpty()) known[known.lastIndex] = known.last().let { it.first to it.second + odd }
            return (if (inHand && here.isNotEmpty()) here.chunked(FEW).map { R.string.house_edit_add_this to it } else emptyList()) + known.filter { it.second.isNotEmpty() }
        }

        /** Two rows of them. */
        const val FEW = 8
    }
}
