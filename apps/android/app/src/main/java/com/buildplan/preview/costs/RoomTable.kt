package com.buildplan.preview.costs

/**
 * A house's published room table, as the project page prints it (storey, number, name, net area), shipped beside the
 * scene. K1 charged costs to these rows; K1.5 charges them to the plan's regions and names a region from here when it
 * matches ([RoomRegions]), keeping the row's `GROUND#4` beside the region's id so either can find the room again.
 */
data class TableRoom(val key: String, val storey: String, val index: Int, val label: String, val areaM2: Double)

data class RoomTable(val source: String, val rooms: List<TableRoom>) {
    init {
        require(rooms.isNotEmpty()) { "a room table has rooms" }
        require(rooms.map { it.key }.toSet().size == rooms.size) { "a room key appears once" }
    }

    fun room(key: String): TableRoom? = rooms.firstOrNull { it.key == key }

    companion object {
        const val SCHEMA = "buildapp.published-room-table"
        const val VERSION = 1

        /**
         * The table from its transport rows, or null when there is none to trust: another schema or version, or no
         * valid row. A row that breaks a rule (blank name, area not positive, key not `<storey>#<index>`, a repeat) is
         * left out rather than guessed at.
         */
        fun of(schema: String, version: Int, source: String, rows: List<TableRoom>): RoomTable? {
            if (schema != SCHEMA || version != VERSION) return null
            val valid = rows
                .filter { r ->
                    r.label.isNotBlank() && r.storey.isNotBlank() && r.index > 0 && r.areaM2.isFinite() && r.areaM2 > 0.0 && r.key == "${r.storey}#${r.index}"
                }
                .distinctBy { it.key }
            return if (valid.isEmpty()) null else RoomTable(source, valid)
        }

        /** The table an index entry carries, or null (no table, or none to trust). */
        fun of(dto: com.buildplan.preview.scene.SceneRoomTableDto?): RoomTable? = dto?.let { t ->
            of(t.schema, t.schemaVersion, t.source, t.rooms.map { TableRoom(it.key, it.storey, it.index, it.label, it.areaM2) })
        }
    }
}

/** A storey of the scene, as the scene lists its levels: the fallback when a house has no room table. */
data class SceneLevelRef(val index: Int, val label: String?)

/** A storey a cost can be charged to: [role] is the room table's storey, [levelIndex] the scene's level. */
data class StoreyChoice(val key: String, val role: String?, val levelIndex: Int?, val levelLabel: String?)

/**
 * What the entry card offers as targets. K1.5: with a plan of the model, its storeys and its regions (named from the
 * room table where they match it). Without a plan, as K1: with a room table its storeys and rooms; without one no
 * rooms and the scene's levels as storeys — whole house and outside are always offered. [rooms] stays the table's
 * rows, so a cost saved by K1 under `GROUND#4` keeps its name.
 */
data class CostTargetChoices(val storeys: List<StoreyChoice>, val rooms: List<TableRoom>, val plan: CostPlan = CostPlan.NONE) {
    val hasRooms: Boolean get() = if (plan.isEmpty) rooms.isNotEmpty() else plan.hasRegions

    fun storey(key: String): StoreyChoice? = storeys.firstOrNull { it.key == key }

    fun room(key: String): TableRoom? = rooms.firstOrNull { it.key == key }

    fun roomsOf(storeyKey: String): List<TableRoom> = rooms.filter { it.storey == storeyKey }

    companion object {
        fun of(table: RoomTable?, levels: List<SceneLevelRef>, plan: CostPlan = CostPlan.NONE): CostTargetChoices {
            if (!plan.isEmpty) {
                val storeys = plan.storeys.map { s ->
                    val key = plan.storeyKeyOf(s.levelId) ?: "LEVEL#${s.levelIndex}"
                    StoreyChoice(key = key, role = key.takeUnless { it.startsWith("LEVEL#") }, levelIndex = s.levelIndex, levelLabel = s.levelLabel.ifBlank { null })
                }
                return CostTargetChoices(storeys, table?.rooms.orEmpty(), plan)
            }
            if (table != null) {
                val storeys = table.rooms.map { it.storey }.distinct().map { StoreyChoice(key = it, role = it, levelIndex = null, levelLabel = null) }
                return CostTargetChoices(storeys, table.rooms)
            }
            val storeys = levels.distinctBy { it.index }.sortedBy { it.index }.map { StoreyChoice(key = "LEVEL#${it.index}", role = null, levelIndex = it.index, levelLabel = it.label) }
            return CostTargetChoices(storeys, emptyList())
        }
    }
}
