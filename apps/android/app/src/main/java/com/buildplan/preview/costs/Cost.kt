package com.buildplan.preview.costs

import com.buildplan.preview.progress.ConstructionStageKey
import java.time.LocalDate

/** The nature of an expense: the groupings the statistics will report on. Anything finer is a category. */
enum class CostType { MATERIAL, LABOR, SERVICE, TRANSPORT, RENTAL, FORMALITIES, OTHER }

/**
 * Which room a share is for (K1.5). A room is a region of the model's plan, named by the scene's room object id
 * ([regionId]); beside it the project page's room table keys ([tableKeys], e.g. `GROUND#4`) when the region is those
 * rows without doubt, so a cost still finds its room when the model is regenerated. A cost saved by K1 has only the
 * table key: it stays as it is, and is shown under that name, until it is edited.
 */
data class RoomRef(val regionId: String?, val tableKeys: List<String> = emptyList()) {
    init {
        require(regionId == null || regionId.isNotBlank()) { "a region id is not blank" }
        require(regionId != null || tableKeys.isNotEmpty()) { "a room is named by its region or by the room table" }
        require(tableKeys.all { it.isNotBlank() } && tableKeys.toSet().size == tableKeys.size) { "table keys are distinct and not blank" }
    }

    /** What makes two shares the same room: the region when there is one, else the table rows. */
    val identity: String get() = regionId?.let { "region:$it" } ?: ("table:" + tableKeys.joinToString("+"))

    companion object {
        /** A K1 share: one table key. */
        fun table(key: String) = RoomRef(null, listOf(key))
    }
}

/**
 * One room's share of a cost, in basis points (10 000 = 100 %). A share, never an amount: no split can turn one
 * 1 000 zł cost into more than 1 000 zł.
 */
data class RoomShare(val room: RoomRef, val basisPoints: Int) {
    init {
        require(basisPoints in 0..Shares.FULL) { "a room share is within 0..${Shares.FULL} bp (was $basisPoints)" }
    }
}

/** What a cost is for. It classifies the one amount and never adds another. */
sealed interface CostTarget {
    /** The whole house, or the build as a whole (a permit, a site toilet). */
    data object WholeHouse : CostTarget

    /**
     * One storey, by its key: the room table's storey (`GROUND`, `ATTIC`) when the table's storeys pair with the
     * model's, otherwise the scene level's `LEVEL#<index>`.
     */
    data class Storey(val storeyKey: String) : CostTarget {
        init {
            require(storeyKey.isNotBlank()) { "a storey target names its storey" }
        }
    }

    /**
     * One room or several, in the order the owner picked them (that order gives each its colour and breaks ties when
     * groszy are shared out). The shares sum to exactly 10 000 bp.
     * [equalAmounts] records a deliberate equal split. Without this flag the saved percentages
     * are authoritative, even if they happen to match a rounded display of equal shares.
     */
    data class Rooms(val shares: List<RoomShare>, val equalAmounts: Boolean = false) : CostTarget {
        init {
            require(shares.isNotEmpty()) { "a rooms target names at least one room" }
            require(shares.map { it.room.identity }.toSet().size == shares.size) { "a room appears once in a cost's split" }
            require(shares.sumOf { it.basisPoints.toLong() } == Shares.FULL.toLong()) { "room shares must sum to 100 %" }
            require(!equalAmounts || shares.map { it.basisPoints } == Shares.equal(shares.size)) { "inconsistent equal room split" }
        }

        val rooms: List<RoomRef> get() = shares.map { it.room }

        /** Each room's part of [amount], exact to the grosz and summing to it ([Shares.allocate]). */
        fun split(amount: Money): List<Pair<RoomShare, Money>> = shares.zip(Shares.allocate(amount, shares.map { it.basisPoints }, equalAmounts))
    }

    /** Outside the house: the plot, the fence, the drive, the garden. */
    data object Outside : CostTarget
}

/**
 * One recorded expense of one house.
 *
 * [amount] is the gross amount actually paid and the only figure totals are built from. The category, the "drobne"
 * flag, the target, the type and the stage classify that same money. [date] is a calendar day with no time zone.
 * The id is stable across edits; [createdAtEpochMs] never changes after the first save.
 *
 * @property minor "Drobne / akcesoria": nails, screws, cleaners bought for this category — the same category, flagged,
 *   so a later statistic can say "główne 2 600 + drobne 600".
 * @property receipts the pictures of its receipt or invoice, by their files in [ReceiptStore].
 * @property warrantyUntil the last day of the warranty that came with it.
 */
data class Cost(
    val id: String,
    val name: String,
    val amount: Money,
    val date: LocalDate,
    val categoryKey: String,
    val minor: Boolean,
    val target: CostTarget,
    val type: CostType,
    val stage: ConstructionStageKey?,
    val quantity: Quantity?,
    val note: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val receipts: List<String> = emptyList(),
    val warrantyUntil: LocalDate? = null,
) {
    init {
        require(id.isNotBlank()) { "a cost has an id" }
        require(receipts.size <= MAX_RECEIPTS && receipts.toSet().size == receipts.size) { "cost $id: at most $MAX_RECEIPTS receipts, each once" }
        require(name.isNotBlank() && name.length <= MAX_NAME) { "cost $id: a name of 1..$MAX_NAME characters" }
        require(name == name.trim()) { "cost $id: the name is stored trimmed" }
        require(amount.isPositive) { "cost $id: the amount paid is positive (refunds are not recorded yet)" }
        require(categoryKey.isNotBlank()) { "cost $id: a category" }
        require(note == null || (note.isNotBlank() && note.length <= MAX_NOTE)) { "cost $id: a note is text of at most $MAX_NOTE characters, or absent" }
        require(updatedAtEpochMs >= createdAtEpochMs) { "cost $id: updated before it was created" }
    }

    companion object {
        const val MAX_NAME = 120
        const val MAX_NOTE = 1_000
        const val MAX_RECEIPTS = 8
    }
}

/**
 * Splitting one amount between rooms, exactly.
 *
 * Shares are integer basis points summing to [FULL]. Money is split by the largest-remainder method in the minor
 * unit: each room first gets the floor of its exact part, then the groszy left over go one each to the rooms with the
 * largest remainders, ties going to the room picked first. The parts always sum to the amount, and the same input
 * gives the same parts on every phone.
 */
object Shares {
    const val FULL = 10_000

    /** [n] equal shares; the basis points that do not divide go one each to the first rooms. */
    fun equal(n: Int): List<Int> {
        require(n > 0) { "at least one room" }
        val base = FULL / n
        val rest = FULL % n
        return List(n) { i -> base + if (i < rest) 1 else 0 }
    }

    fun allocate(amount: Money, shares: List<Int>, equalAmounts: Boolean = false): List<Money> {
        require(shares.isNotEmpty() && shares.all { it in 0..FULL } && shares.sumOf { it.toLong() } == FULL.toLong()) { "shares are 0..$FULL bp and sum to $FULL" }
        require(!amount.isNegative) { "a split amount is not negative" }
        if (equalAmounts) {
            require(shares == equal(shares.size)) { "inconsistent equal room split" }
            // Round once, in groszy. A third rounded to 33.34 % first would move
            // an extra 6.66 zł into the first room on a 100 000 zł invoice.
            val each = amount.minorUnits / shares.size
            val extra = amount.minorUnits % shares.size
            return List(shares.size) { i -> Money(each + if (i < extra) 1L else 0L, amount.currency) }
        }
        // Divide before multiplying so even Long.MAX_VALUE groszy can be apportioned.
        val whole = amount.minorUnits / FULL
        val residual = shares.map { (amount.minorUnits % FULL) * it }
        val floors = shares.mapIndexed { i, bp -> whole * bp + residual[i] / FULL }
        var left = amount.minorUnits - floors.sum()
        val order = shares.indices.sortedWith(compareByDescending<Int> { residual[it] % FULL }.thenBy { it })
        val parts = floors.toMutableList()
        for (i in order) {
            if (left == 0L) break
            parts[i] += 1
            left -= 1
        }
        return parts.map { Money(it, amount.currency) }
    }

    /**
     * Move the divider between room [divider] and room [divider] + 1 to [positionBp] of the bar (0..[FULL]), snapped
     * to [step] and held between its neighbouring dividers. Only the two rooms beside it change; the sum stays [FULL].
     */
    fun moveDivider(shares: List<Int>, divider: Int, positionBp: Int, step: Int = 100): List<Int> {
        require(divider in 0 until shares.size - 1) { "divider $divider of ${shares.size - 1}" }
        val before = shares.take(divider).sum()
        val after = before + shares[divider] + shares[divider + 1]
        val snapped = if (step > 1) Math.floorDiv(positionBp + step / 2, step) * step else positionBp
        val at = snapped.coerceIn(before, after)
        return shares.toMutableList().also {
            it[divider] = at - before
            it[divider + 1] = after - at
        }
    }

    /** Re-split after the picked rooms changed: equal shares in the new order. */
    fun reset(rooms: List<RoomRef>): List<RoomShare> =
        // no rooms left (the last one unpicked) is no split, not an error (K1 threw here)
        if (rooms.isEmpty()) emptyList() else rooms.zip(equal(rooms.size)).map { (r, bp) -> RoomShare(r, bp) }
}
