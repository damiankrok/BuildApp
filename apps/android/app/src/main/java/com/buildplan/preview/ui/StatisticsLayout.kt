package com.buildplan.preview.ui

import com.buildplan.preview.R
import com.buildplan.preview.costs.Money
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/** The same focus, cost breakdown and drill-down are shared by all three layouts. */
internal enum class StatisticsLayout(val label: Int) {
    MODEL(R.string.stats_layout_model), RING(R.string.stats_layout_ring), LIST(R.string.stats_layout_list);

    /** The storey overview is a pickable plan. A ring belongs beside the whole house or inside a room. */
    fun projectRing(level: Boolean, room: Boolean): Boolean = this == MODEL && (!level || room)

    companion object {
        fun read(saved: String?) = entries.firstOrNull { it.name == saved } ?: MODEL
    }
}

/** From a storey, enter its first/last room. Inside a room wrap on that storey only. */
internal fun StatisticsFocus.step(roomIds: List<String>, direction: Int): StatisticsFocus {
    if (levelId == null || roomIds.isEmpty() || direction == 0) return this
    val current = roomIds.indexOf(roomId)
    val next = when {
        current < 0 -> if (direction > 0) 0 else roomIds.lastIndex
        roomIds.size == 1 -> return copy(roomId = null)
        else -> Math.floorMod(current + direction, roomIds.size)
    }
    return copy(roomId = roomIds[next])
}

internal const val TOP_SLICES = 5
internal const val INNER_RADIUS = 0.63

/** Combine the tail only in a pie, and keep it separate from any user-defined category key. */
internal fun sliceData(lines: List<SpendingLine>, total: Money, other: String): List<SpendingSlice> {
    if (total.isZero) return emptyList()
    val grouped = lines.size > TOP_SLICES + 1
    val visible = if (!grouped) lines else lines.take(TOP_SLICES) + SpendingLine(
        "remaining", other, Money.sum(lines.drop(TOP_SLICES).map { it.amount }, total.currency), OtherInk,
    )
    return visible.mapIndexed { i, line ->
        SpendingSlice(line, line.amount.minorUnits.toDouble() / total.minorUnits, grouped && i == TOP_SLICES)
    }
}

/** Clockwise from twelve o'clock, in chart radii. Works in display space or after unprojecting onto a floor. */
internal fun List<SpendingSlice>.hitSlice(x: Double, y: Double): SpendingSlice? {
    if (isEmpty() || hypot(x, y) !in INNER_RADIUS..1.0) return null
    val fraction = (atan2(x, -y) / (2 * PI) + 1.0) % 1.0
    var end = 0.0
    for (slice in this) {
        end += slice.share
        if (fraction < end) return slice
    }
    return last()
}
