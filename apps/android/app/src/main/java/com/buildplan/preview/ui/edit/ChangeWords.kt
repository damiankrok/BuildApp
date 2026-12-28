package com.buildplan.preview.ui.edit

import com.buildplan.preview.R
import com.buildplan.preview.edit.BeforeAfter
import com.buildplan.preview.edit.ChangedThing
import com.buildplan.preview.edit.ChangedValue
import com.buildplan.preview.edit.HouseChanges
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** One change as it is read: what it is and where, and what became of it. */
internal class ChangeLine(val target: String?, val title: String, val more: String)

internal class ChangeSection(val title: String, val lines: List<ChangeLine>)

/**
 * The engine's list of changes in words: the same on the glass, in the PDF and wherever else a designer reads it.
 * [say]: a string resource with its places filled in. [rooms] and [storeys]: names by id.
 */
internal class ChangeWords(private val say: (Int, Array<out Any>) -> String, private val rooms: Map<String, String>, private val storeys: Map<String, String>) {
    private fun s(id: Int, vararg a: Any) = say(id, a)

    fun sections(c: HouseChanges): List<ChangeSection> {
        val (spaces, things) = c.changes.partition { it.kind == "ROOM" }
        val (openings, rest) = things.partition { it.kind in OPENINGS }
        val (walls, others) = rest.partition { it.kind == "WALL" || it.kind == "PARTITION" }
        return listOf(
            ChangeSection(s(R.string.house_changes_rooms), spaces.map(::line)),
            ChangeSection(s(R.string.house_changes_walls), walls.map(::line)),
            ChangeSection(s(R.string.house_changes_openings), openings.map(::line)),
            ChangeSection(s(R.string.house_changes_others), others.map(::line)),
        ).filter { it.lines.isNotEmpty() }
    }

    fun checks(c: HouseChanges): List<String> = c.checks.mapNotNull { EditWords.checks[it] }.map { s(it) }

    /** "Podłogi razem: 162,6 m² → 170,1 m²", and the ground the house covers. */
    fun sums(c: HouseChanges): List<String> = listOfNotNull(
        c.floor.takeIf { it.after > 0 }?.let { s(R.string.house_changes_floor, went(it)) },
        c.footprint?.let { s(R.string.house_changes_footprint, went(it)) },
    )

    fun line(t: ChangedThing): ChangeLine {
        val kind = EditWords.kinds[t.kind]?.let { s(it) } ?: EditWords.plain(t.kind)
        val named = rooms[t.target]
        val storey = t.levelId?.let(storeys::get)
        val where = t.rooms.mapNotNull(rooms::get).distinct().joinToString(" / ")
        val what = if (t.kind == "ROOM" || t.kind == "LEVEL") named ?: storey?.takeIf { t.kind == "LEVEL" } ?: kind else named ?: kind
        val at = listOfNotNull(where.takeIf { it.isNotEmpty() && t.kind != "ROOM" }, storey?.takeIf { t.kind != "LEVEL" }).joinToString(", ")
        val title = s(R.string.house_changes_title, s(EditWords.changes.getValue(if (t.code in EditWords.changes) t.code else "CHANGED")), if (named != null) what else what.replaceFirstChar { it.lowercaseChar() }) + if (at.isEmpty()) "" else " ($at)"
        val more = listOfNotNull(t.moved?.takeIf { it >= 0.005 }?.let { s(R.string.house_changes_moved, EditNumbers.say("LENGTH", it)) }) + t.values.map { value(it, t.kind) }
        return ChangeLine(t.target.takeIf { t.code != "REMOVED" }, title, more.joinToString(" · "))
    }

    private fun value(v: ChangedValue, kind: String): String {
        val name = (EditWords.on["$kind.${v.param}"] ?: EditWords.params[v.param])?.let { s(it) } ?: EditWords.plain(v.param)
        val a = v.before?.let { word(v, it) }
        val b = v.after?.let { word(v, it) }
        return "$name: " + if (a != null && b != null) s(R.string.house_changes_from_to, a, b) else a ?: b ?: "–"
    }

    private fun word(v: ChangedValue, p: kotlinx.serialization.json.JsonPrimitive): String? {
        if (!p.isString) {
            p.booleanOrNull?.let { return s(if (it) R.string.house_edit_yes else R.string.house_edit_no) }
            return p.doubleOrNull?.let { EditNumbers.say(v.type, it) }
        }
        val text = p.contentOrNull ?: return null
        return if (v.type == "CHOICE") EditWords.options["${v.param}.$text"]?.let { s(it) } ?: EditWords.plain(text) else text
    }

    private fun went(v: BeforeAfter): String {
        val a = EditNumbers.say("AREA", v.before)
        val b = EditNumbers.say("AREA", v.after)
        return if (a == b) b else s(R.string.house_changes_from_to, a, b)
    }

    private companion object { val OPENINGS = setOf("OPENING", "WINDOW", "DOOR", "GARAGE_DOOR", "PASSAGE") }
}
