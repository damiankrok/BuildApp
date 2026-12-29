package com.buildplan.preview.progress

/**
 * How the house stands on its plot today, worked out from what the owner recorded — and never saved.
 *
 * Two records say something about it: the stages the owner marked (`ConstructionProgressState`) and the bills already
 * paid (`costs.BuildCosts`). Each is read into a [BuildEvidence]; the two are joined and give one [BuildState], which is
 * all the 3D needs to draw a hole in the ground, bare blocks or a plastered room. Nothing here writes to either record
 * and nothing here is a stage of the saved list: a [BuildPhase] is finer than a stage (digging, footings and the slab
 * are all "Fundamenty") and exists only while the app runs.
 *
 * The house is a chain: a bill for the roof means there are walls under it, and under them a foundation. What is done
 * to it afterwards — the walls inside, the facade, the garden — is not a link of that chain, so a paid fence never
 * builds a house and a painted room says nothing about the facade.
 */
enum class BuildPhase {
    /** The plot, bare earth: nothing dug yet. */
    SITE,

    /** Trenches a metre deep under the walls; the earth inside the house stays. */
    EXCAVATION,

    /** The footings are poured, once, over their reinforcement and between boards that still stand (1433). */
    FOOTINGS,

    /** The boards are off and the foundation is insulated, the trenches still open. */
    FOUNDATION_WALLS,

    /** The trenches are filled back and the ground slab lies on them. */
    BASE_SLAB,
    /** The walls that stand on the ground slab, up to the floor over them where the house has one. */
    WALLS,

    /** The floor poured on those walls, still on its props. */
    FLOOR_SLAB,

    /** The walls on that floor; in a house without one [WALLS] is all of them. */
    UPPER_WALLS,

    /** The concrete under the slopes and over the rooms, still on its props: the attic's floor (1425). */
    ROOF_SLAB,
    ROOF,
    JOINERY,
    ;

    /** The stage of the saved list this belongs to. */
    val stage: ConstructionStageKey
        get() = when (this) {
            SITE -> ConstructionStageKey.SITE_PREPARATION
            EXCAVATION, FOOTINGS, FOUNDATION_WALLS, BASE_SLAB -> ConstructionStageKey.FOUNDATIONS
            WALLS, UPPER_WALLS -> ConstructionStageKey.WALLS
            FLOOR_SLAB -> ConstructionStageKey.FLOOR_SLAB
            ROOF_SLAB, ROOF -> ConstructionStageKey.ROOF
            JOINERY -> ConstructionStageKey.JOINERY
        }
}

/** What the inner face of a wall is. [rank] is how far the work has got: plaster and boards are two ways to the same step. */
enum class RoomFinish(val rank: Int) {
    BLOCKS(0),
    PLASTER(1),
    BOARDS(1),

    /** Gładź: the smooth coat on plaster or on boards. */
    SMOOTH(2),
    PAINT(3),
}

enum class FacadeFinish { BLOCKS, INSULATION, DONE }

/** Which walls an inner finish is on. */
sealed interface FinishScope {
    val width: Int

    data object House : FinishScope { override val width get() = 2 }
    data class Level(val levelId: String) : FinishScope { override val width get() = 1 }
    data class Room(val objectId: String) : FinishScope { override val width get() = 0 }
}

/** One record's word on the inside: [finish] on the walls of [scope]. Later claims stand later in the list. */
data class FinishClaim(val scope: FinishScope, val finish: RoomFinish)

data class BuildEvidence(
    /** The furthest link of the chain anything speaks of, or null when nothing speaks of the house. */
    val structure: BuildPhase? = null,
    val inside: List<FinishClaim> = emptyList(),
    val facade: FacadeFinish = FacadeFinish.BLOCKS,
    /** The garden is laid: grass instead of earth, and what stands in it. */
    val lawn: Boolean = false,
    /** The fence alone. */
    val fence: Boolean = false,
    /** The heaps and hollows of the plot are gone (1433). */
    val levelled: Boolean = false,
    /** The owner has bought a robot that mows. */
    val mower: Boolean = false,
) {
    val isEmpty: Boolean get() = this == NONE

    operator fun plus(o: BuildEvidence) = BuildEvidence(
        listOfNotNull(structure, o.structure).maxOrNull(), inside + o.inside,
        maxOf(facade, o.facade), lawn || o.lawn, fence || o.fence, levelled || o.levelled, mower || o.mower,
    )

    companion object {
        val NONE = BuildEvidence()

        /** What the marked stages say. A stage in progress stands as far as its own percentage where that can be drawn. */
        fun of(progress: ConstructionProgressState?): BuildEvidence =
            progress?.stages.orEmpty().filter { it.status != StageStatus.NOT_STARTED }
                .fold(NONE) { sum, s -> sum + (s.stageKey?.let { of(it, if (s.status == StageStatus.DONE) 1.0 else s.completion, s.status == StageStatus.DONE) } ?: NONE) }

        /** Every stage up to and including [stage], finished: a look back along the timeline. */
        fun through(stage: ConstructionStageKey): BuildEvidence =
            ConstructionStageKey.entries.filter { it <= stage }.fold(NONE) { sum, s -> sum + of(s, 1.0, true) }

        fun of(stage: ConstructionStageKey, completion: Double, done: Boolean): BuildEvidence = when (stage) {
            ConstructionStageKey.PLOT_PURCHASE, ConstructionStageKey.DESIGN, ConstructionStageKey.PERMITS -> BuildEvidence(BuildPhase.SITE)
            // Its topsoil off and its heaps levelled: the end of this stage, as nothing can be set out before it.
            ConstructionStageKey.SITE_PREPARATION -> BuildEvidence(BuildPhase.SITE, levelled = done || completion >= 0.5)
            ConstructionStageKey.FOUNDATIONS -> BuildEvidence(when {
                done -> BuildPhase.BASE_SLAB
                completion < 0.25 -> BuildPhase.EXCAVATION
                completion < 0.6 -> BuildPhase.FOOTINGS
                completion < 0.9 -> BuildPhase.FOUNDATION_WALLS
                else -> BuildPhase.BASE_SLAB
            })
            ConstructionStageKey.WALLS -> BuildEvidence(BuildPhase.WALLS)
            ConstructionStageKey.FLOOR_SLAB -> BuildEvidence(BuildPhase.FLOOR_SLAB)
            ConstructionStageKey.ROOF -> BuildEvidence(BuildPhase.ROOF)
            ConstructionStageKey.JOINERY, ConstructionStageKey.ELECTRICAL, ConstructionStageKey.PLUMBING,
            ConstructionStageKey.HEATING -> BuildEvidence(BuildPhase.JOINERY)
            ConstructionStageKey.PLASTERING, ConstructionStageKey.SCREED ->
                BuildEvidence(BuildPhase.JOINERY, listOf(FinishClaim(FinishScope.House, RoomFinish.PLASTER)))
            ConstructionStageKey.FACADE -> BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE)
            ConstructionStageKey.FINISHING ->
                BuildEvidence(BuildPhase.JOINERY, listOf(FinishClaim(FinishScope.House, if (done) RoomFinish.PAINT else RoomFinish.SMOOTH)))
            ConstructionStageKey.GARDEN -> BuildEvidence(lawn = true, fence = true)
        }
    }
}

/** Which records the picture comes from, for the one line that says so. */
enum class BuildSource { PROGRESS, COSTS, BOTH }

/** The house as it stands; see the file's head. Always a state with a house begun: without one the design is shown. */
data class BuildState(
    val structure: BuildPhase,
    val facade: FacadeFinish,
    val lawn: Boolean,
    val fence: Boolean,
    val source: BuildSource,
    private val claims: List<FinishClaim>,
    /** The plot has been evened out; until then it lies in heaps and hollows, as no plot is flat to begin with (OWNER, 1433). */
    val levelled: Boolean = true,
    /** The robot that mows stands in its station. */
    val mower: Boolean = false,
) {
    /** The finish of a room's walls. A narrower word beats a wider one of the same rank, a later one an earlier. */
    fun insideOf(roomId: String?, levelId: String?): RoomFinish {
        var best = RoomFinish.BLOCKS
        var width = Int.MAX_VALUE
        for (c in claims) {
            val applies = when (val s = c.scope) {
                FinishScope.House -> true
                is FinishScope.Level -> s.levelId == levelId
                is FinishScope.Room -> s.objectId == roomId
            }
            if (!applies || c.finish.rank < best.rank || c.finish.rank == best.rank && c.scope.width > width) continue
            best = c.finish
            width = c.scope.width
        }
        return best
    }

    /** The furthest work done anywhere inside. */
    val inside: RoomFinish get() = claims.maxByOrNull { it.finish.rank }?.finish ?: RoomFinish.BLOCKS

    /** The finish the whole house has, whatever single rooms have beyond it. */
    val insideEverywhere: RoomFinish get() = insideOf(null, null)

    val pitOpen: Boolean get() = structure in BuildPhase.EXCAVATION..BuildPhase.FOUNDATION_WALLS

    /** Nothing is left to build: the design itself. */
    val isWhole: Boolean get() = structure == BuildPhase.JOINERY && facade == FacadeFinish.DONE && lawn && insideEverywhere == RoomFinish.PAINT

    companion object {
        /** Null when neither record says the house was begun: the finished design is shown, as it always was. */
        fun of(progress: BuildEvidence, costs: BuildEvidence = BuildEvidence.NONE): BuildState? {
            val all = progress + costs
            val structure = all.structure ?: return null
            val source = when {
                costs.structure == null -> BuildSource.PROGRESS
                progress.structure == null -> BuildSource.COSTS
                else -> {
                    // Named after the record that carries the picture; both when each adds something of its own.
                    val a = state(progress, structure, BuildSource.BOTH)
                    val b = state(costs, structure, BuildSource.BOTH)
                    val c = state(all, structure, BuildSource.BOTH)
                    if (progress.structure >= structure && a.drawnAs(c)) BuildSource.PROGRESS
                    else if (costs.structure >= structure && b.drawnAs(c)) BuildSource.COSTS
                    else BuildSource.BOTH
                }
            }
            return state(all, structure, source)
        }

        private fun state(e: BuildEvidence, structure: BuildPhase, source: BuildSource) =
            BuildState(structure, e.facade, e.lawn, e.fence || e.lawn, source, e.inside, e.levelled || e.lawn || structure > BuildPhase.SITE, e.mower && e.lawn)
    }

    private fun drawnAs(o: BuildState): Boolean {
        if (facade != o.facade || lawn != o.lawn || fence != o.fence || levelled != o.levelled || mower != o.mower) return false
        val scopes = (claims + o.claims).map { it.scope }.distinct() + FinishScope.House
        return scopes.all { s ->
            val room = (s as? FinishScope.Room)?.objectId
            val level = (s as? FinishScope.Level)?.levelId
            insideOf(room, level) == o.insideOf(room, level)
        }
    }
}
