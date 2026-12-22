package com.buildplan.preview.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.buildplan.preview.R
import com.buildplan.preview.presentation.HeldPlant
import com.buildplan.preview.presentation.Plant
import com.buildplan.preview.presentation.PlantBed
import com.buildplan.preview.presentation.PlantGround
import com.buildplan.preview.presentation.PlantKind

/**
 * One visit to the garden editor: what grows, what is chosen, what is in hand and the way back. [bed] changes only when
 * something is put down; a plant being carried lives in [held], so nothing else has to follow the finger. Every change
 * is one step of undo.
 */
internal class GardenSession(private val ground: PlantGround, start: PlantBed, private val wild: PlantBed) {
    var bed by mutableStateOf(start)
        private set
    var chosen by mutableStateOf<Int?>(null)
        private set
    var held by mutableStateOf<HeldPlant?>(null)
        private set
    /** What the last action has to say, in place of the hint. */
    var notice by mutableStateOf<Int?>(null)
        private set
    private val past = mutableStateListOf<PlantBed>()
    private var sizing: PlantBed? = null
    val canUndo get() = past.isNotEmpty()
    val plant get() = bed[chosen]
    val full get() = bed.plants.size >= PlantBed.LIMIT
    val isWild get() = bed == wild
    /** The plant in hand came from the palette and is not in the garden yet. */
    val fresh get() = held?.let { bed[it.plant.seed] == null } == true

    fun choose(seed: Int?) {
        chosen = seed?.takeIf { bed[it] != null }
        notice = null
    }

    /** The next plant after the chosen one, for whoever cannot point at it. */
    fun chooseNext(step: Int) {
        if (bed.plants.isEmpty()) return
        val at = bed.plants.indexOfFirst { it.seed == chosen }
        choose(bed.plants[(if (at < 0 && step < 0) 0 else at + step).mod(bed.plants.size)].seed)
    }

    fun grab(seed: Int) {
        val p = bed[seed] ?: return
        choose(seed)
        held = HeldPlant(p)
    }

    /** A new plant out of the palette, in hand at a place. False when the garden is full. */
    fun bring(kind: PlantKind, x: Double, z: Double): Boolean {
        if (refuse()) return false
        chosen = null
        held = HeldPlant(sprout(kind, x, z))
        carry(x, z, false)
        return true
    }

    fun carry(x: Double, z: Double, leaving: Boolean) {
        val p = (held ?: return).plant.copy(x = x, z = z).snapped()
        held = HeldPlant(p, leaving || ground.allows(p, bed.plants), leaving)
    }

    /** Put down: where it is, at the nearest free place, or into the basket. */
    fun drop() {
        val h = held ?: return
        held = null
        notice = null
        if (h.leaving) {
            if (bed[h.plant.seed] != null) take(h.plant.seed)
            return
        }
        val at = ground.nearest(h.plant.snapped(), bed.plants)
        if (at == null) { notice = R.string.garden_no_room; return }
        change(bed.with(at))
        chosen = at.seed
        if (!h.allowed) notice = R.string.garden_beside
    }

    /** The touch was taken away: everything stands where it stood. */
    fun letGo() { held = null }

    /** Planted near a place, with room for its crown when there is any. */
    fun add(kind: PlantKind, x: Double, z: Double): Boolean {
        if (refuse()) return false
        val p = sprout(kind, x, z)
        return plantNear(p)
    }

    private fun plantNear(p: Plant): Boolean {
        val near = ground.nearest(p, bed.plants, ROOMY) ?: ground.nearest(p, bed.plants)
        if (near == null) { notice = R.string.garden_no_room; return false }
        change(bed.with(near))
        chosen = near.seed
        return true
    }

    private fun refuse(): Boolean {
        notice = if (full) R.string.garden_full else null
        return full
    }

    private fun sprout(kind: PlantKind, x: Double, z: Double): Plant {
        val seed = bed.freeSeed()
        // No two the same way round, but a row and a bench begin square to the house.
        return Plant(kind, x, z, 1.0, if (kind.row > 0) 0.0 else (seed * 137 % 360).toDouble(), seed).snapped()
    }

    fun duplicate() {
        val p = plant ?: return
        if (refuse()) return
        plantNear(p.copy(x = p.x + p.kind.row * 2 * p.size + if (p.kind.row > 0) 0.4 else p.spread, seed = bed.freeSeed()).snapped())
    }

    fun remove() { chosen?.let(::take) }

    private fun take(seed: Int) {
        change(bed.without(seed))
        chosen = null
        notice = R.string.garden_removed
    }

    /** While the slider moves. The place is looked for when it is let go. */
    fun size(value: Double) {
        val p = plant ?: return
        if (sizing == null) sizing = bed
        bed = bed.with(p.copy(size = value.coerceIn(PlantBed.MIN_SIZE, PlantBed.MAX_SIZE)).snapped())
    }

    fun sized() {
        val before = sizing ?: return
        sizing = null
        val p = plant
        val at = p?.let { ground.nearest(it, bed.plants) }
        bed = before
        if (at == null) { notice = R.string.garden_no_room; return }
        change(before.with(at))
    }

    fun turn(degrees: Double) = settle { it.copy(turnDeg = it.turnDeg + degrees) }
    fun nudge(dx: Double, dz: Double) = settle { it.copy(x = it.x + dx, z = it.z + dz) }

    private fun settle(make: (Plant) -> Plant) {
        val p = plant ?: return
        val at = ground.nearest(make(p).snapped(), bed.plants)
        if (at == null) notice = R.string.garden_no_room else change(bed.with(at))
    }

    fun restore() {
        change(wild)
        chosen = null
        notice = R.string.garden_restored
    }

    fun undo() {
        bed = past.removeLastOrNull() ?: return
        held = null
        notice = null
        if (bed[chosen] == null) chosen = null
    }

    private fun change(next: PlantBed) {
        notice = null
        if (next == bed) return
        if (past.size == HISTORY) past.removeAt(0)
        past += bed
        bed = next
    }

    private companion object {
        const val HISTORY = 60
        /** How far apart crowns are planted by a tap on the palette: they may just meet. */
        const val ROOMY = 0.85
    }
}
