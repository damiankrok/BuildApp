package com.buildplan.preview.presentation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What can be planted, or stood, in the garden. Metres at size 1: [height], how far the crown reaches ([spread]), the
 * solid part at the ground ([foot]), and half the length of a kind that is a row rather than a round thing ([row],
 * along its own x). [sway] is how far the top moves in the wind, 0 for what does not bend.
 *
 * The names are saved. Add kinds at will, never rename one.
 */
internal enum class PlantKind(
    val height: Double, val spread: Double, val foot: Double, val row: Double = 0.0, val sway: Double = 0.0, val tree: Boolean = false,
) {
    LEAFY(4.2, 1.55, 0.34, sway = 0.13, tree = true),
    BIRCH(5.0, 1.15, 0.28, sway = 0.19, tree = true),
    CONIFER(4.6, 1.20, 0.34, sway = 0.09, tree = true),
    APPLE(3.2, 1.35, 0.30, sway = 0.08, tree = true),
    BLOSSOM(3.5, 1.45, 0.30, sway = 0.11, tree = true),
    MAPLE(2.6, 1.30, 0.28, sway = 0.09, tree = true),
    SHRUB(1.15, 0.80, 0.42, sway = 0.025),
    HYDRANGEA(1.05, 0.75, 0.50, sway = 0.03),
    ROSE(1.0, 0.55, 0.36, sway = 0.035),
    LAVENDER(0.62, 0.95, 0.26, row = 0.62, sway = 0.035),
    GRASSES(1.45, 0.70, 0.34, sway = 0.13),
    FLOWERS(0.55, 0.75, 0.55, sway = 0.035),
    SUNFLOWERS(1.95, 0.55, 0.34, sway = 0.08),
    HEDGE(1.15, 0.95, 0.32, row = 0.56),
    MUSHROOMS(0.42, 0.45, 0.32),
    ROCK(0.80, 0.80, 0.58),
    BENCH(0.95, 0.95, 0.36, row = 0.50),
    BIRDBATH(0.95, 0.45, 0.32);
}

/**
 * One plant: where its foot stands, in metres from the centre of the model as [Plot] counts them, its size, the way it
 * faces, and a [seed] which chooses among the slightly different plants of a kind. The seed is also its name within
 * one garden, so it stays the same plant while it is moved or grown.
 */
internal data class Plant(val kind: PlantKind, val x: Double, val z: Double, val size: Double = 1.0, val turnDeg: Double = 0.0, val seed: Int = 1) {
    val height get() = kind.height * size
    val spread get() = kind.spread * size

    /** To the centimetre and the degree, finer than a finger: what is saved, so a saved plant stands exactly where it was put. */
    fun snapped() = copy(x = hundredths(x), z = hundredths(z), size = hundredths(size), turnDeg = turnDeg.roundToInt().mod(360).toDouble())
    private fun hundredths(v: Double) = (v * 100).roundToInt() / 100.0

    /** The points the plant stands on: one, or three along a row. */
    inline fun everyFoot(test: (Double, Double) -> Boolean): Boolean {
        if (kind.row == 0.0) return test(x, z)
        // The same turn as the drawn model: its x axis goes to (cos, -sin).
        val a = turnDeg * PI / 180
        val dx = cos(a) * kind.row * size
        val dz = -sin(a) * kind.row * size
        return test(x, z) && test(x + dx, z + dz) && test(x - dx, z - dz)
    }
}

/** How much of the garden stands: all of it, only its trees (they were there before the builders), or nothing. */
internal enum class PlantStand {
    ALL, TREES, NONE;
    fun shows(p: Plant) = this == ALL || this == TREES && p.kind.tree
}

/** Everything planted on one plot. */
internal data class PlantBed(val plants: List<Plant> = emptyList()) {
    operator fun get(seed: Int?) = plants.firstOrNull { it.seed == seed }

    fun with(plant: Plant) = PlantBed(if (get(plant.seed) == null) plants + plant else plants.map { if (it.seed == plant.seed) plant else it })
    fun without(seed: Int) = PlantBed(plants.filter { it.seed != seed })
    fun freeSeed() = (plants.maxOfOrNull { it.seed } ?: 0) + 1

    fun encode() = (listOf(FORM) + plants.map { it.snapped().run { "${kind.name},$x,$z,$size,${turnDeg.toInt()},$seed" } }).joinToString("|")

    companion object {
        /** The most one plot carries: a rich garden, and still a light one to draw. */
        const val LIMIT = 80
        const val MIN_SIZE = 0.6
        const val MAX_SIZE = 1.5
        const val FORM = "OGROD1"

        /**
         * A saved garden, or null when there is none or it cannot be read, and then the automatic planting stands. An
         * empty garden is a choice and comes back empty. A kind of a newer version is left out, the rest is kept.
         */
        fun decode(value: String?): PlantBed? {
            val fields = value?.split('|') ?: return null
            if (fields.first() != FORM) return null
            val plants = ArrayList<Plant>()
            val seeds = HashSet<Int>()
            for (text in fields.drop(1)) {
                val f = text.split(',')
                if (f.size != 6) return null
                val n = f.subList(1, 5).map { it.toDoubleOrNull()?.takeIf(Double::isFinite) ?: return null }
                val seed = f[5].toIntOrNull()?.takeIf { it > 0 } ?: return null
                val kind = PlantKind.entries.firstOrNull { it.name == f[0] } ?: continue
                if (!seeds.add(seed) || plants.size == LIMIT) continue
                plants += Plant(kind, n[0], n[1], n[2].coerceIn(MIN_SIZE, MAX_SIZE), n[3].mod(360.0), seed)
            }
            return PlantBed(plants)
        }
    }
}
