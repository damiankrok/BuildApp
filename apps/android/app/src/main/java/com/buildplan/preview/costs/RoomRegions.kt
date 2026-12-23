package com.buildplan.preview.costs

import kotlin.math.abs
import kotlin.math.max

/**
 * K1.5: which rows of the project page's room table a plan region is. The plan's regions are what the owner taps; the
 * table's rows are what the page calls the rooms. The two are matched per storey and only where the evidence allows:
 *
 * 1. Names. The model's own word for a room (its usage, which the analyzer reads from the plan's printed numbers)
 *    narrows the rows to those of that name, of about the region's size.
 * 2. Areas, only where areas can say it. One row whose area lies within the region's tolerance, or — an open plan,
 *    one region the page divides — several rows whose areas sum within it. When the rows confirmed by name on a
 *    storey are mostly off by more than the tolerance (the page prints net areas, and under a sloping roof they are
 *    well below the floor the model encloses), that storey's areas are not the model's and nothing is matched by
 *    area there: a sum that happens to fit would be a coincidence presented as a fact.
 *
 * In both, a row taken without doubt by one region is no longer a candidate for another, repeated until nothing
 * changes. Two readings that both fit stay two readings ([RegionName.Ambiguous]): the closest, the first or the "more
 * sensible" is a definition the source did not give. A region nothing fits is [RegionName.Unnamed] and is called by
 * its area. The tolerance is the error of placing the region's wall faces: [FACE_SLACK_M] along its whole outline (a
 * room of 5 m² moves by about 0.5 m², a 47 m² open plan by about 1.9 m²), never below [MIN_TOLERANCE_M2].
 */
sealed interface RegionName {
    /** One row, or the rows of an open plan, without doubt. */
    data class Table(val keys: List<String>) : RegionName

    /** More than one reading fits; each is one row or several. */
    data class Ambiguous(val readings: List<List<String>>) : RegionName

    data object Unnamed : RegionName
}

object RoomRegions {
    const val FACE_SLACK_M = 0.05
    const val MIN_TOLERANCE_M2 = 0.2

    /**
     * A row named like the region still has to be roughly its size: a reading off by more than this share of the
     * region's area is another room of the same name.
     */
    const val NAMED_RELATIVE = 0.25

    /** The most rows one open-plan region is read as. */
    const val MAX_OPEN_PLAN = 4

    fun toleranceOf(region: PlanRegion): Double = max(MIN_TOLERANCE_M2, region.perimeterM * FACE_SLACK_M)

    /** What matching found on one storey, and whether its areas could be used. */
    data class Outcome(val names: Map<String, RegionName>, val areasComparable: Boolean)

    fun match(regions: List<PlanRegion>, rows: List<TableRoom>): Map<String, RegionName> = matchStorey(regions, rows).names

    fun matchStorey(regions: List<PlanRegion>, rows: List<TableRoom>): Outcome {
        val resolved = LinkedHashMap<String, List<String>>()
        val ambiguous = LinkedHashMap<String, List<List<String>>>()
        val open = regions.sortedBy { it.id }.toMutableList()
        // 1. names
        settle(open, resolved, ambiguous, rows) { r, free -> byName(r, free, rows) }
        val named = regions.filter { resolved[it.id] != null && byName(it, rows, rows) != null }
        val close = named.count { r -> resolved.getValue(r.id).singleOrNull()?.let { k -> rows.first { it.key == k } }?.let { abs(it.areaM2 - r.areaM2) <= toleranceOf(r) } == true }
        val comparable = close * 2 >= named.size
        // 2. areas, where they are the model's
        if (comparable) settle(open, resolved, ambiguous, rows) { r, free -> byArea(r, free) }
        val names = regions.associate { r ->
            r.id to when {
                resolved[r.id] != null -> RegionName.Table(resolved.getValue(r.id))
                ambiguous[r.id] != null -> RegionName.Ambiguous(ambiguous.getValue(r.id))
                else -> RegionName.Unnamed
            }
        }
        return Outcome(names, comparable)
    }

    /**
     * Resolve the [open] regions that have exactly one reading, take their rows, and again, until nothing changes;
     * then name the rest that still have several readings. Two regions both sure of one row are neither.
     */
    private fun settle(
        open: MutableList<PlanRegion>,
        resolved: MutableMap<String, List<String>>,
        ambiguous: MutableMap<String, List<List<String>>>,
        rows: List<TableRoom>,
        readingsOf: (PlanRegion, List<TableRoom>) -> List<List<String>>?,
    ) {
        while (true) {
            val taken = resolved.values.flatten().toSet()
            val free = rows.filter { it.key !in taken }
            val readings = open.associate { it.id to readingsOf(it, free).orEmpty() }
            val sure = open.filter { readings.getValue(it.id).size == 1 }
            if (sure.isEmpty()) break
            val claims = sure.flatMap { r -> readings.getValue(r.id).single().map { it to r.id } }.groupBy({ it.first }, { it.second })
            val contested = claims.filterValues { it.size > 1 }.values.flatten().toSet()
            var progressed = false
            for (r in sure) {
                if (r.id in contested) {
                    ambiguous[r.id] = sure.filter { it.id in contested }.flatMap { readings.getValue(it.id) }.distinct()
                } else {
                    resolved[r.id] = readings.getValue(r.id).single()
                    progressed = true
                }
                open.remove(r)
            }
            if (!progressed) break
        }
        val taken = resolved.values.flatten().toSet()
        val free = rows.filter { it.key !in taken }
        for (r in open.toList()) {
            val readings = readingsOf(r, free).orEmpty()
            if (readings.size > 1) {
                ambiguous[r.id] = readings
                open.remove(r)
            }
        }
    }

    /**
     * The rows of the region's own name among [free], or null when its usage is not a name the table has (or no row
     * of that name is near its size): those within the area tolerance, else those within [NAMED_RELATIVE].
     */
    fun byName(region: PlanRegion, free: List<TableRoom>, all: List<TableRoom>): List<List<String>>? {
        val usage = region.usage?.trim()?.lowercase() ?: return null
        if (all.none { it.label.trim().lowercase() == usage }) return null
        val a = region.areaM2
        val named = free.filter { it.label.trim().lowercase() == usage }
        val close = named.filter { abs(it.areaM2 - a) <= toleranceOf(region) }
        if (close.isNotEmpty()) return close.map { listOf(it.key) }
        val loose = named.filter { abs(it.areaM2 - a) <= NAMED_RELATIVE * a }
        return loose.takeIf { it.isNotEmpty() }?.map { listOf(it.key) }
    }

    /** One row of the region's area, and every set of 2..[MAX_OPEN_PLAN] rows whose areas sum to it, among [free]. */
    fun byArea(region: PlanRegion, free: List<TableRoom>): List<List<String>> {
        val a = region.areaM2
        val tol = toleranceOf(region)
        val singles = free.filter { abs(it.areaM2 - a) <= tol }.map { listOf(it.key) }
        val combos = ArrayList<List<String>>()
        fun walk(from: Int, picked: List<TableRoom>, sum: Double) {
            if (picked.size >= 2 && abs(sum - a) <= tol) combos.add(picked.map { it.key })
            if (picked.size == MAX_OPEN_PLAN) return
            for (i in from until free.size) {
                val next = sum + free[i].areaM2
                if (next > a + tol) continue
                walk(i + 1, picked + free[i], next)
            }
        }
        walk(0, emptyList(), 0.0)
        return singles + combos
    }
}

/** A region of the plan with what the room table says it is, and the storey it is on. */
class CostRegion(val region: PlanRegion, val storeyKey: String, val name: RegionName) {
    val id: String get() = region.id

    /** The table's keys kept beside the region's id: only when the match is without doubt. */
    val tableKeys: List<String> get() = (name as? RegionName.Table)?.keys.orEmpty()

    val ref: RoomRef get() = RoomRef(region.id, tableKeys)
}

/**
 * The plan the entry card shows: each storey's drawing, the storey key a cost on it is charged to, and its regions
 * named from the room table. [storeyKeyOf] is the room table's storey when the table's storeys and the model's
 * storeys pair one to one from the ground up; otherwise the scene level's `LEVEL#<index>`.
 */
class CostPlan(val storeys: List<StoreyPlan>, val regions: List<CostRegion>, private val storeyKeys: Map<String, String>, val table: RoomTable?) {
    val frame: PlanBounds = FloorPlans.frame(storeys)

    /**
     * K1.10: one storey's own width under the house's common depth — a storey narrower than the house (an attic
     * without the garage) is drawn without the garage's empty strip, at the same scale and height as the others.
     */
    fun frameOf(storey: StoreyPlan): PlanBounds =
        if (storey.bounds.isEmpty) frame else PlanBounds(storey.bounds.minX, frame.minZ, storey.bounds.maxX, frame.maxZ)

    val isEmpty: Boolean get() = storeys.isEmpty()

    val hasRegions: Boolean get() = regions.isNotEmpty()

    fun storeyKeyOf(levelId: String): String? = storeyKeys[levelId]

    fun storeyOf(storeyKey: String): StoreyPlan? = storeys.firstOrNull { storeyKeys[it.levelId] == storeyKey }

    private val regionsById = regions.associateBy { it.id }

    fun region(id: String): CostRegion? = regionsById[id]

    fun regionsOn(levelId: String): List<CostRegion> = regions.filter { it.region.levelId == levelId }

    /**
     * The region a saved share is for: by its region id when the model still has it; else by its table keys, when
     * exactly one region is, without doubt, those rows (a K1 cost saved as `GROUND#4`, or a model regenerated since).
     */
    fun resolve(ref: RoomRef): CostRegion? {
        ref.regionId?.let { id -> region(id)?.let { return it } }
        if (ref.tableKeys.isEmpty()) return null
        val holding = regions.filter { r -> r.tableKeys.isNotEmpty() && r.tableKeys.containsAll(ref.tableKeys) }
        return holding.singleOrNull()
    }

    /**
     * The shares of a saved cost in the plan's terms: each resolved to its region (with the region's current keys),
     * shares that land on one region joined, the rest kept as they were (shown under their old name).
     */
    fun resolveShares(shares: List<RoomShare>): List<RoomShare> {
        val out = LinkedHashMap<String, Pair<RoomRef, Int>>()
        for (s in shares) {
            val ref = resolve(s.room)?.ref ?: s.room
            val seen = out[ref.identity]
            out[ref.identity] = ref to (seen?.second ?: 0) + s.basisPoints
        }
        return out.values.map { (ref, bp) -> RoomShare(ref, bp) }
    }

    /** Preserve the equal split setting when regeneration only renamed the rooms.
     * A merged region represents several original shares and needs their combined weight. */
    fun resolveTarget(target: CostTarget.Rooms): CostTarget.Rooms {
        val resolved = resolveShares(target.shares)
        return CostTarget.Rooms(resolved, target.equalAmounts && resolved.size == target.shares.size)
    }

    /** Group money in the same order as [resolveShares]. Allocate the original invoice
     * before merging the aliases, exactly as statistics do, to keep the last grosz in its room. */
    fun resolveAmounts(target: CostTarget.Rooms, amount: Money): List<Money> {
        val totals = linkedMapOf<String, Money>()
        for ((share, part) in target.split(amount)) {
            val identity = (resolve(share.room)?.ref ?: share.room).identity
            totals.merge(identity, part, Money::plus)
        }
        return totals.values.toList()
    }

    companion object {
        val NONE = CostPlan(emptyList(), emptyList(), emptyMap(), null)

        /**
         * [delivered]: the plan of the house as it was delivered, when the owner has edited it since. The published
         * table is about that house: a room the owner made larger is still the same room, though its area is no longer
         * the printed one, and a room they added is not one of the table's.
         */
        fun of(storeys: List<StoreyPlan>, table: RoomTable?, delivered: CostPlan? = null): CostPlan {
            if (delivered != null) {
                val keys = storeys.associate { it.levelId to (delivered.storeyKeyOf(it.levelId) ?: "LEVEL#${it.levelIndex}") }
                val regions = storeys.flatMap { s -> s.regions.map { CostRegion(it, keys.getValue(s.levelId), delivered.region(it.id)?.name ?: RegionName.Unnamed) } }
                return CostPlan(storeys, regions, keys, table)
            }
            val withRooms = storeys.filter { it.regions.isNotEmpty() }
            val tableStoreys = table?.rooms?.map { it.storey }?.distinct().orEmpty()
            val paired: Map<String, String> =
                if (tableStoreys.isNotEmpty() && tableStoreys.size == withRooms.size) withRooms.map { it.levelId }.zip(tableStoreys).toMap() else emptyMap()
            val keys = storeys.associate { it.levelId to (paired[it.levelId] ?: "LEVEL#${it.levelIndex}") }
            val regions = storeys.flatMap { s ->
                val storeyKey = keys.getValue(s.levelId)
                val rows = if (paired.containsKey(s.levelId)) table?.rooms?.filter { it.storey == storeyKey }.orEmpty() else emptyList()
                val names = if (rows.isEmpty()) emptyMap() else RoomRegions.match(s.regions, rows)
                s.regions.map { CostRegion(it, storeyKey, names[it.id] ?: RegionName.Unnamed) }
            }
            return CostPlan(storeys, regions, keys, table)
        }
    }
}
