package com.buildplan.preview.edit

import com.buildplan.preview.scene.BundleVec3
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * `packages/editing/src/protocol.ts` as the app reads and writes it. Points are in the MODEL's frame: only
 * `ModelFrame` turns them into the renderer's. Codes are words of `packages/editing/src/vocabulary.json`.
 */
@Serializable
data class EditParam(
    val key: String,
    val group: String = "SIZE",
    /** LENGTH, AREA (m²), ANGLE, COUNT, CHOICE, TOGGLE or COLOUR. */
    val type: String,
    val value: JsonPrimitive? = null,
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
    val options: List<String> = emptyList(),
    /** Where the number is measured on the house: the two ends of its tape, model frame; empty: nowhere in particular. */
    val line: List<BundleVec3> = emptyList(),
)

/** What a value lines up with (`guides` of the vocabulary), and the two ends of the line to draw while it does, model frame. */
@Serializable
data class EditGuide(
    val value: Double,
    val code: String,
    val target: String? = null,
    val line: List<BundleVec3> = emptyList(),
)

@Serializable
data class EditAxis(
    val param: String,
    val axis: BundleVec3,
    /** What one metre along [axis] adds to [param]. */
    val perMetre: Double = 1.0,
    val min: Double,
    val max: Double,
    val step: Double = 0.01,
    /** The values of [guides], nearest first. */
    val snaps: List<Double> = emptyList(),
    val guides: List<EditGuide> = emptyList(),
)

@Serializable
data class EditHandle(
    val key: String,
    /** SIDE, CORNER, MOVE, TOP, or TURN: round [at] about its one axis, right-handed in the model, in degrees. */
    val shape: String,
    val at: BundleVec3,
    val axes: List<EditAxis>,
    /** LOCAL: along the thing's own slope; WORLD: level and plumb; null: either way. */
    val frame: String? = null,
)

@Serializable
data class EditAction(val code: String)

@Serializable
data class EditSheet(
    val target: String,
    val kind: String,
    val name: String? = null,
    val params: List<EditParam> = emptyList(),
    val handles: List<EditHandle> = emptyList(),
    val actions: List<EditAction> = emptyList(),
    val additions: List<String> = emptyList(),
    /** A side of the house is no object of the scene: what it is made of, and its outline as closed loops, model frame. */
    val parts: List<String> = emptyList(),
    val outline: List<List<BundleVec3>> = emptyList(),
    /** A partition as it runs on the plan; null for everything else. */
    val run: EditRun? = null,
    /** What it mirrors; with the action PAIR and no twin it could be paired with another of its kind. */
    val twin: String? = null,
)

/** A place [t] metres along it is `start + along * t`; [across] leads from its one face to the other. The model's x and z. */
@Serializable
data class EditRun(val start: DrawnPoint, val along: DrawnPoint, val across: DrawnPoint, val length: Double, /** What lies between the walls that meet it. */ val pieces: List<EditSpan> = emptyList())

@Serializable
data class EditSpan(val from: Double, val to: Double)

/** One edit; [type] says which of the others it uses. Built by the companion's functions only. */
@Serializable
data class Edit(
    val type: String,
    val target: String? = null,
    val what: String? = null,
    val host: String? = null,
    val at: BundleVec3? = null,
    val values: Map<String, JsonElement>? = null,
    val span: EditSpan? = null,
    val with: String? = null,
) {
    companion object {
        fun set(target: String, values: Map<String, JsonElement>) = Edit("SET", target = target, values = values)
        fun add(what: String, at: BundleVec3, host: String? = null, values: Map<String, JsonElement>? = null) =
            Edit("ADD", what = what, host = host, at = at, values = values)
        fun remove(target: String, span: EditSpan? = null) = Edit("REMOVE", target = target, span = span)
        fun duplicate(target: String, at: BundleVec3? = null) = Edit("DUPLICATE", target = target, at = at)
        fun split(target: String, at: BundleVec3) = Edit("SPLIT", target = target, at = at)
        fun mirror(target: String) = Edit("MIRROR", target = target)
        /** [twin] mirrors [target] from now on; null lets the pair go. */
        fun pair(target: String, twin: String?) = Edit("PAIR", target = target, with = twin)
    }
}

@Serializable
data class EditNotice(val code: String, val target: String? = null, val count: Int? = null, val value: Double? = null)

@Serializable
data class EditState(
    val revision: Int = 0,
    val editCount: Int = 0,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** The scene bundle of this revision; null: the delivered scene stands. */
    val scene: String? = null,
    val changed: List<String> = emptyList(),
    val created: List<String> = emptyList(),
    val removed: List<String> = emptyList(),
    val notices: List<EditNotice> = emptyList(),
    val select: String? = null,
)

/** One mesh of an object as an edit would leave it: x, y, z of three corners a triangle, millimetres of the model's frame. */
@Serializable
class EditSolid(val id: String, val part: String, val material: String? = null, val at: IntArray = IntArray(0))

/** An object that has only gone from its place, by so many millimetres of the model's frame. */
@Serializable
class EditMoved(val id: String, val by: List<Int> = emptyList())

/**
 * [lines]: x, y, z of both ends of each segment, model frame. [hidden]: objects the lines stand in for. Of a storey seen
 * from above there are no lines: [moved], [solids] and [plan] say what becomes of it, [hidden] what the solids replace.
 */
@Serializable
class EditPreview(
    val lines: List<Double> = emptyList(),
    val hidden: List<String> = emptyList(),
    val values: Map<String, JsonElement> = emptyMap(),
    val notices: List<EditNotice> = emptyList(),
    val solids: List<EditSolid> = emptyList(),
    val moved: List<EditMoved> = emptyList(),
    val plan: DrawnPlan? = null,
    /** It cannot be done, and why. Only of a storey seen from above. */
    val refusal: EditRefusal? = null,
)

@Serializable
data class EditRefusal(val code: String, val target: String? = null, val limit: Double? = null)
