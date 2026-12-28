package com.buildplan.preview.edit

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * The house as a floor plan, and what was made of it, as the engine tells them (`EditPlan` and `HouseChanges` of
 * `packages/editing/src/protocol.ts`). Points are the MODEL's x and z. The app draws these and works nothing out.
 */
@Serializable
data class DrawnPoint(val x: Double, val z: Double)

@Serializable
data class DrawnBounds(val minX: Double, val maxX: Double, val minZ: Double, val maxZ: Double)

@Serializable
data class DrawnWall(
    val id: String,
    /** EXTERIOR or INTERIOR. */
    val kind: String,
    val polygon: List<DrawnPoint>,
    /** It ends under the cut: only seen from above. */
    val low: Boolean = false,
    val thickness: Double = 0.0,
) {
    val outside: Boolean get() = kind == "EXTERIOR"
}

@Serializable
data class DrawnLeaf(val hinge: DrawnPoint, val shut: DrawnPoint, val open: DrawnPoint)

@Serializable
data class DrawnOpening(
    val id: String,
    val wallId: String,
    /** WINDOW, BALCONY_DOOR, DOOR, GARAGE_DOOR or PASSAGE. */
    val kind: String,
    /** Outer face from start to end, then the inner face back; one for each leaf of the wall. */
    val quads: List<List<DrawnPoint>> = emptyList(),
    val width: Double = 0.0,
    val height: Double = 0.0,
    val sill: Double = 0.0,
    val leaves: List<DrawnLeaf> = emptyList(),
)

@Serializable
data class DrawnRoom(val id: String, val name: String? = null, val polygon: List<DrawnPoint>, val holes: List<List<DrawnPoint>> = emptyList(), val area: Double = 0.0, val at: DrawnPoint)

@Serializable
data class DrawnStair(val id: String, val arrives: Boolean = false, val outline: List<DrawnPoint> = emptyList(), val treads: List<List<DrawnPoint>> = emptyList(), val way: List<DrawnPoint> = emptyList())

@Serializable
data class DrawnShape(val id: String, val kind: String = "", val polygon: List<DrawnPoint>)

@Serializable
data class DrawnLevel(
    val id: String,
    val name: String? = null,
    val index: Int = 0,
    val elevation: Double = 0.0,
    val area: Double = 0.0,
    val bounds: DrawnBounds? = null,
    val walls: List<DrawnWall> = emptyList(),
    val openings: List<DrawnOpening> = emptyList(),
    val rooms: List<DrawnRoom> = emptyList(),
    val stairs: List<DrawnStair> = emptyList(),
    val chimneys: List<DrawnShape> = emptyList(),
    /** Terraces, landings, balconies. */
    val beside: List<DrawnShape> = emptyList(),
)

@Serializable
data class DrawnPlan(val levels: List<DrawnLevel> = emptyList())

@Serializable
data class ChangedValue(val param: String, val type: String = "LENGTH", val before: JsonPrimitive? = null, val after: JsonPrimitive? = null)

/** One thing that is not as it was delivered. */
@Serializable
data class ChangedThing(
    /** ADDED, REMOVED or CHANGED. */
    val code: String,
    val target: String,
    val kind: String,
    val name: String? = null,
    val levelId: String? = null,
    val rooms: List<String> = emptyList(),
    val moved: Double? = null,
    val values: List<ChangedValue> = emptyList(),
)

@Serializable
data class BeforeAfter(val before: Double, val after: Double)

@Serializable
data class HouseChanges(val changes: List<ChangedThing> = emptyList(), val checks: List<String> = emptyList(), val floor: BeforeAfter = BeforeAfter(0.0, 0.0), val footprint: BeforeAfter? = null)
