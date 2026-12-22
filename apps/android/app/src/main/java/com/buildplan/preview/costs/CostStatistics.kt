package com.buildplan.preview.costs

import com.buildplan.preview.progress.ConstructionStageKey as Stage

internal enum class Breakdown { CATEGORY, STAGE, PLACE, TYPE }

internal object Place {
    const val DIRECT = "direct"
    const val OUTSIDE = "outside"
    const val UNKNOWN = "unknown"
    fun floor(key: String) = "floor:$key"
    fun room(id: String) = "room:$id"
}

internal data class CostPortion(val cost: Cost, val amount: Money)

internal class Spending(
    val total: Money,
    val categories: Map<String, Money>,
    val stages: Map<Stage?, Money>,
    val allocations: Map<String, Money>,
    val types: Map<CostType, Money> = emptyMap(),
    val places: Map<String, Spending> = emptyMap(),
) {
    /** A place can hold only part of one bill, even when viewed from the whole house. */
    fun entries(book: CostBook, group: Breakdown, key: String?): List<CostPortion> {
        val amounts = if (key != null && group == Breakdown.PLACE) places[key]?.allocations ?: return emptyList()
            else allocations
        return book.newestFirst.mapNotNull { cost ->
            val part = amounts[cost.id] ?: return@mapNotNull null
            val matches = key == null || when (group) {
                Breakdown.CATEGORY -> cost.categoryKey == key
                Breakdown.STAGE -> cost.stage?.key.orEmpty() == key
                Breakdown.TYPE -> cost.type.name == key
                Breakdown.PLACE -> true
            }
            if (matches) CostPortion(cost, part) else null
        }
    }

    val design: Money get() = stages[Stage.DESIGN] ?: Money.zero(total.currency)
    val openShell: Money get() = Money.sum(
        listOf(Stage.FOUNDATIONS, Stage.WALLS, Stage.FLOOR_SLAB, Stage.ROOF).mapNotNull(stages::get),
        total.currency,
    )
    val closedShell: Money get() = openShell + (stages[Stage.JOINERY] ?: Money.zero(total.currency))
}

/** A house, a storey and a room are different views of the same ledger. A room split is allocated once, in groszy. */
internal class CostStatistics(val book: CostBook, choices: CostTargetChoices) {
    private val empty = Spending(Money.zero(book.currency), emptyMap(), emptyMap(), emptyMap())
    private val house = Bucket(book.currency)
    private val rooms = mutableMapOf<String, Bucket>()
    private val plan = choices.plan
    private val knownStoreys = choices.storeys.map { it.key }.toSet()
    private val levelKeys = plan.storeys.associate { "LEVEL#${it.levelIndex}" to plan.storeyKeyOf(it.levelId) }

    init {
        for (cost in book.costs) {
            house.add(cost, cost.amount)
            when (val target = cost.target) {
                is CostTarget.Storey -> addFloor(canonical(target.storeyKey), cost, cost.amount, Place.DIRECT)
                is CostTarget.Rooms -> for ((share, amount) in target.split(cost.amount)) {
                    if (amount.isZero) continue
                    val region = plan.resolve(share.room)
                    val storey = region?.storeyKey ?: share.room.tableKeys
                        .mapNotNull { choices.room(it)?.storey }
                        .takeIf { it.size == share.room.tableKeys.size }
                        ?.distinct()?.singleOrNull()?.let(::canonical)
                    val child = addFloor(storey, cost, amount, region?.let { Place.room(it.id) } ?: Place.UNKNOWN)
                    if (region != null && child != null) rooms[region.id] = child
                }
                CostTarget.WholeHouse -> house.child(Place.DIRECT).add(cost, cost.amount)
                CostTarget.Outside -> house.child(Place.OUTSIDE).add(cost, cost.amount)
            }
        }
        house.result()
        book.newestFirst
    }

    private fun canonical(key: String): String? = levelKeys[key] ?: key.takeIf { it in knownStoreys }

    private fun addFloor(key: String?, cost: Cost, amount: Money, part: String): Bucket? {
        if (key == null) {
            house.child(Place.UNKNOWN).add(cost, amount)
            return null
        }
        val floor = house.child(Place.floor(key))
        floor.add(cost, amount)
        return floor.child(part).also { it.add(cost, amount) }
    }

    fun spending(storey: String? = null, room: String? = null): Spending {
        if (storey == null) return if (room == null) house.result() else rooms[room]?.result() ?: empty
        val key = canonical(storey) ?: return empty
        val floor = house.result().places[Place.floor(key)] ?: return empty
        return if (room == null) floor else floor.places[Place.room(room)] ?: empty
    }

    /** The yard is counted on its own: the costs recorded outside the house. They are in the whole's total too. */
    fun yard(): Spending = house.result().places[Place.OUTSIDE] ?: empty

    private class Bucket(currency: CurrencyCode) {
        private var total = Money.zero(currency)
        private val allocations = linkedMapOf<String, Money>()
        private val categories = linkedMapOf<String, Money>()
        private val stages = linkedMapOf<Stage?, Money>()

        private val types = linkedMapOf<CostType, Money>()
        private val children = linkedMapOf<String, Bucket>()
        fun child(key: String) = children.getOrPut(key) { Bucket(total.currency) }

        fun add(cost: Cost, amount: Money) {
            total += amount
            allocations.merge(cost.id, amount, Money::plus)
            categories.merge(cost.categoryKey, amount, Money::plus)
            types.merge(cost.type, amount, Money::plus)
            stages.merge(cost.stage, amount, Money::plus)
        }

        // The tree is complete before any scope is queried. Share child summaries between scopes.
        private val summary: Spending by lazy {
            Spending(total, categories, stages, allocations, types, children.mapValues { it.value.result() })
        }
        fun result(): Spending = summary
    }
}
