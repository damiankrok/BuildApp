package com.buildplan.preview.ui

import androidx.annotation.StringRes
import com.buildplan.preview.R
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What a number of an element is, and how it is said. */
internal enum class MeasureKind(@StringRes val label: Int, val unit: String = "m") {
    LENGTH(R.string.fact_length),
    WIDTH(R.string.fact_width),
    HEIGHT(R.string.fact_height),
    DEPTH(R.string.fact_depth),
    THICKNESS(R.string.fact_thickness),
    AREA(R.string.fact_area, "m²"),
    /** Without the openings: what a plasterer pays for. */
    NET_AREA(R.string.fact_net_area, "m²"),
    ROOF_AREA(R.string.fact_roof_area, "m²"),
    PITCH(R.string.fact_pitch, "°"),
    SILL(R.string.fact_sill),
    FLIGHT(R.string.fact_flight),
    RISERS(R.string.fact_risers, ""),
}

/** One number; [source]: the design's own, otherwise read off the model's shape. */
internal data class ElementSize(val kind: MeasureKind, val value: Double, val source: Boolean) {
    /** The number alone. A measured area is not known to a hundredth, and does not pretend to be. */
    val digits: String get() = when {
        kind == MeasureKind.RISERS -> String.format(Locale.ROOT, "%.0f", value)
        kind == MeasureKind.PITCH -> String.format(Locale.ROOT, "%.1f", value).removeSuffix(".0").replace('.', ',')
        kind.unit == "m²" && !source -> areaValue(value)
        else -> metresValue(value)
    }
    val text: String get() = if (kind.unit == "°") "$digits°" else if (kind.unit.isEmpty()) digits else "$digits ${kind.unit}"
}

/**
 * The size of an element, each quantity once. The design's own figure is said where the model's shape bears it out;
 * where the shape says otherwise (a wall cut by the roof is lower than its storey) the shape is said, because it is
 * what the owner looks at. Never both, and nothing where neither is known.
 */
internal class ElementMeasures(
    val figure: ElementFigure?,
    /** Along the figure's foot and up its side. */
    val across: ElementSize?,
    val up: ElementSize?,
    /** At most three more, the most asked for first. */
    val beside: List<ElementSize>,
) {
    val isEmpty: Boolean get() = figure == null && across == null && up == null && beside.isEmpty()

    companion object {
        /**
         * Whom a touch on [o] means. An opening is only the reveals round what stands in it: the owner touched the
         * window, not the hole — and in a roof the rooflight or the chimney that goes through.
         */
        fun subject(o: SceneObject, scene: ModelScene): SceneObject = when (o.kind) {
            "opening", "roofOpening" -> scene.objects.firstOrNull { f -> f.hasGeometry && f.metadata?.relations.orEmpty().any { it.targetId == o.id && it.role.startsWith("fills ") } }
                ?: o.metadata?.relations.orEmpty().firstOrNull { it.role == "passes" }?.let { scene.objectById(it.targetId) }?.takeIf { it.hasGeometry }
                ?: o
            else -> o
        }

        /** How far a source figure and the drawn shape may differ and still be the same measure, metres. */
        const val SAME_M = 0.06

        fun of(o: SceneObject, scene: ModelScene): ElementMeasures {
            val facts = Facts(o)
            // What is left of an opening are its reveals, seen edge on: it is drawn by its size instead.
            val read = if (o.kind == "opening") null else ElementFigure.read(o, scene)
            val f = read?.figure
            val sized = when (o.kind) {
                "wall", "wallPanel" -> wall(o, scene, read, facts)
                "window", "door", "rooflight", "opening", "surfaceRegion" -> pane(o, read, facts)
                "roof", "roofPlane" -> {
                    val (a, b) = plan(f, facts.pair("Footprint"))
                    val pitch = (facts["Pitch"]?.let { ElementSize(MeasureKind.PITCH, it, true) } ?: read?.let { ElementSize(MeasureKind.PITCH, it.pitch, false) })?.takeIf { it.value > 0.5 }
                    val area = read?.let { ElementSize(if (pitch == null) MeasureKind.AREA else MeasureKind.ROOF_AREA, it.area, false) }
                    Sized(a, b, listOf(pitch, area, if (pitch == null) thickness(read, facts) else null))
                }
                "room" -> {
                    val (a, b) = plan(f, null)
                    Sized(a, b, listOf(facts["Floor area"]?.let { ElementSize(MeasureKind.AREA, it, true) } ?: flat(read)))
                }
                "stair" -> {
                    val (a, b) = plan(f, facts.pair("Footprint"))
                    val flight = facts["Width"]?.let { ElementSize(MeasureKind.FLIGHT, it, true) }
                    val rise = facts["Total rise"]?.let { ElementSize(MeasureKind.HEIGHT, it, true) }
                    Sized(a, b, listOf(facts["Risers"]?.let { ElementSize(MeasureKind.RISERS, it, true) }, flight, rise))
                }
                "chimney", "linearSolid", "railing" -> post(o, read, facts)
                "slab", "terrace", "balcony", "platform" -> {
                    val (a, b) = plan(f, facts.pair("Footprint"))
                    Sized(a, b, listOf(facts["Area"]?.let { ElementSize(MeasureKind.AREA, it, true) } ?: flat(read), thickness(read, facts)))
                }
                "roofOpening" -> plan(f, facts.pair("Footprint")).let { (a, b) -> Sized(a, b) }
                else -> f?.let { Sized(own(MeasureKind.WIDTH, it.width), own(MeasureKind.HEIGHT, it.height), listOf(own(MeasureKind.DEPTH, read.depth))) } ?: Sized(null, null)
            }
            fun known(m: ElementSize?) = m?.takeIf { it.value.isFinite() && it.value > 0.004 }
            val drawn = f ?: if (o.kind != "opening") null else sized.across?.let { w -> sized.up?.let { ElementFigure.hole(w.value, it.value) } }
            return ElementMeasures(drawn, known(sized.across), known(sized.up), sized.beside.mapNotNull(::known).take(3))
        }

        private class Sized(val across: ElementSize?, val up: ElementSize?, val beside: List<ElementSize?> = emptyList())

        private fun own(kind: MeasureKind, value: Double) = ElementSize(kind, value, false)

        /** The source's figure when the shape agrees with it to [slack], else the shape's. */
        private fun weigh(kind: MeasureKind, stated: Double?, shape: Double?, slack: Double = max(SAME_M, (shape ?: 0.0) * 0.02)): ElementSize? = when {
            stated != null && (shape == null || abs(stated - shape) <= slack) -> ElementSize(kind, stated, true)
            shape != null -> own(kind, shape)
            else -> null
        }

        private fun thickness(read: ElementFigure.Companion.Reading?, facts: Facts) = weigh(MeasureKind.THICKNESS, facts["Thickness"], read?.depth, SAME_M)

        /** The floor seen from above, unless pieces lie on it and would be counted twice. */
        private fun flat(read: ElementFigure.Companion.Reading?): ElementSize? =
            read?.takeIf { it.figure.plan && it.area <= it.figure.width * it.figure.height * 1.01 }?.let { own(MeasureKind.AREA, it.area) }

        /** Both ways of a plan. The source does not say which of its two numbers runs which way; the shape does. */
        private fun plan(f: ElementFigure?, stated: Pair<Double, Double>?): Pair<ElementSize?, ElementSize?> {
            f ?: return stated?.let { ElementSize(MeasureKind.LENGTH, max(it.first, it.second), true) to ElementSize(MeasureKind.WIDTH, min(it.first, it.second), true) } ?: (null to null)
            val long = f.width >= f.height
            fun near(a: Double) = stated?.let { if (abs(it.first - a) <= abs(it.second - a)) it.first else it.second }
            return weigh(if (long) MeasureKind.LENGTH else MeasureKind.WIDTH, near(f.width), f.width) to
                weigh(if (long) MeasureKind.WIDTH else MeasureKind.LENGTH, near(f.height), f.height)
        }

        private fun wall(o: SceneObject, scene: ModelScene, read: ElementFigure.Companion.Reading?, facts: Facts): Sized {
            val f = read?.figure
            val thick = facts["Thickness"] ?: read?.depth ?: 0.0
            // At a corner one wall runs past the other: its length on the drawing may be a thickness shorter at either end.
            val length = weigh(MeasureKind.LENGTH, facts["Length"], f?.width, 2 * thick + SAME_M)
            val height = weigh(MeasureKind.HEIGHT, facts["Height"], f?.height, SAME_M)
            if (read == null || f == null || length == null || height == null) return Sized(length, height, listOf(thickness(read, facts)))
            var gaps = 0.0
            var counted = true
            for (hole in scene.objects) {
                if (hole.kind != "opening" || hole.metadata?.relations.orEmpty().none { it.role == ElementFigure.HOST && it.targetId == o.id }) continue
                val size = Facts(hole)
                gaps += (size["Width"] ?: 0.0) * (size["Height"] ?: 0.0)
                if (size["Width"] == null || size["Height"] == null) counted = false
            }
            // The face and the openings must make up the wall, or one of them is not what it says.
            val whole = counted && abs(read.filled - read.area - gaps) <= read.filled * 0.02 + 0.05
            val square = abs(read.filled - f.width * f.height) <= read.filled * 0.015
            val gross = if (square) length.value * height.value else read.filled
            return Sized(length, height, listOf(
                thickness(read, facts),
                own(MeasureKind.AREA, gross).takeIf { whole || gaps == 0.0 && counted },
                own(MeasureKind.NET_AREA, gross - gaps).takeIf { whole && gaps > 0.05 && gross > gaps },
            ))
        }

        private fun pane(o: SceneObject, read: ElementFigure.Companion.Reading?, facts: Facts): Sized {
            val stated = facts.pair("Opening size") ?: facts.pair("Size") ?: facts["Width"]?.let { w -> facts["Height"]?.let { w to it } }
            val f = read?.figure
            val w = weigh(MeasureKind.WIDTH, stated?.first, f?.width)
            val h = weigh(MeasureKind.HEIGHT, stated?.second, f?.height)
            val area = if (o.kind == "surfaceRegion") read?.let { own(MeasureKind.AREA, it.area) }
                else if (w != null && h != null) own(MeasureKind.AREA, w.value * h.value) else null
            return Sized(w, h, listOf(area, facts["Sill"]?.takeIf { it > SAME_M }?.let { ElementSize(MeasureKind.SILL, it, true) }))
        }

        private fun post(o: SceneObject, read: ElementFigure.Companion.Reading?, facts: Facts): Sized {
            val f = read?.figure
            val section = facts.pair("Footprint") ?: facts.pair("Section")
            fun near(a: Double?) = if (a == null) null else section?.toList()?.minBy { abs(it - a) }
            val upright = o.kind == "chimney" || o.kind == "linearSolid" && f != null && f.height > f.width
            val across = if (upright) weigh(MeasureKind.WIDTH, near(f?.width), f?.width, SAME_M) else weigh(MeasureKind.LENGTH, facts["Length"], f?.width)
            val up = weigh(MeasureKind.HEIGHT, facts["Height"] ?: facts["Length"]?.takeIf { upright } ?: near(f?.height)?.takeIf { !upright }, f?.height)
            return Sized(across, up, listOf(if (o.kind == "railing") null else weigh(MeasureKind.DEPTH, near(read?.depth), read?.depth, SAME_M)))
        }
    }

    /** The exporter's figures: "7.9 m", "4.668 m × 2.2 m", "40°". Anything that is not a number is not here. */
    private class Facts(o: SceneObject) {
        private val all = o.metadata?.facts.orEmpty().associate { it.label to it.value }

        operator fun get(label: String): Double? = all[label]?.let { ONE.matchEntire(it.trim()) }?.groupValues?.get(1)?.toDoubleOrNull()

        fun pair(label: String): Pair<Double, Double>? {
            val m = all[label]?.let { TWO.matchEntire(it.trim()) } ?: return null
            return (m.groupValues[1].toDoubleOrNull() ?: return null) to (m.groupValues[2].toDoubleOrNull() ?: return null)
        }

        private companion object {
            val ONE = Regex("""(\d+(?:\.\d+)?)\s*(?:m|m²|m2|°)?""")
            val TWO = Regex("""(\d+(?:\.\d+)?)\s*m?\s*[×x]\s*(\d+(?:\.\d+)?)\s*m?""")
        }
    }
}
