package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.RoofCover
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.google.android.filament.MaterialInstance

/**
 * A new coat on the edited house: the colour and the finish chosen run over the old ones from where the finger was, in the
 * material (`paintFront`), over whatever has changed at once — a side of the house is painted across its joins. The house
 * is the new one from the first frame; only what of it is seen yet spreads.
 */
internal class PaintFront {
    private var wet: List<MaterialInstance> = emptyList()
    private var at = Vec3.ZERO
    private var far = 0.0
    private var lasts = 0.0
    private var spent = 0.0

    /** Everything lies: the instances of the house before are never touched again. */
    fun dry() {
        wet = emptyList()
    }

    fun begin(from: Vec3, change: HouseChange, model: ModelEntities, mode: PresentationMode, style: RenderStyle) {
        if (mode.seeThrough) return
        val found = ArrayList<MaterialInstance>()
        far = 0.0
        for (o in change.scene.objects) {
            val was = change.from.objectById(o.id) ?: continue
            val entity = model.byId[o.id] ?: continue
            val before = found.size
            for ((i, part) in o.parts.withIndex()) {
                if (part.part.isTranslucent) continue
                val old = o.partBefore(part, was) ?: continue
                if (old.materialId == part.materialId && change.from.materials[old.materialId] == change.scene.materials[part.materialId]) continue
                val a = mode.appearanceOf(style, part, change.scene.materials[part.materialId], change.scene.styling)
                val b = mode.appearanceOf(style, old, change.from.materials[old.materialId], change.from.styling)
                val p = mode.patternOf(part, change.scene.materials[part.materialId], o)
                val q = mode.patternOf(old, change.from.materials[old.materialId], was)
                if (a.red == b.red && a.green == b.green && a.blue == b.blue && p.contentEquals(q)) continue
                found += entity.instances[i].also { it.setParameter("wasColor", b.red, b.green, b.blue); it.setParameter("wasPattern", q[0], q[1], q[2], q[3]) }
            }
            entity.cover?.let { cover -> tiles(o, was, change, mode)?.let { (r, g, b) -> found += cover.instance.also { it.setParameter("wasColor", r, g, b) } } }
            if (found.size > before) for (c in o.bounds.corners()) far = maxOf(far, (c - from).length)
        }
        if (found.isEmpty()) return
        at = from
        spent = 0.0
        // A wall is painted in half a second, a whole house in a little over one.
        lasts = (360.0 + 62.0 * far).coerceAtMost(1300.0)
        wet = found
        spread(0.02f)
    }

    /** The old colour of a covering that only changed its colour: another covering is laid anew instead. */
    private fun tiles(o: SceneObject, was: SceneObject, change: HouseChange, mode: PresentationMode): Triple<Float, Float, Float>? {
        val now = RoofCover.materialOf(o, change.scene)
        val old = RoofCover.materialOf(was, change.from)
        if (now == old || now?.finishClass != old?.finishClass) return null
        val a = mode.coverAppearance(now)
        val b = mode.coverAppearance(old)
        return if (a.red == b.red && a.green == b.green && a.blue == b.blue) null else Triple(b.red, b.green, b.blue)
    }

    private fun spread(to: Float) {
        for (i in wet) i.setParameter("paintFront", at.x.toFloat(), at.y.toFloat(), at.z.toFloat(), to)
    }

    fun step(ms: Double): Boolean {
        if (wet.isEmpty()) return false
        spent += ms.coerceIn(0.0, 50.0)
        val k = spent / lasts
        if (k >= 1.0) { spread(0f); wet = emptyList(); return true }
        // Off at once, and slower as it runs out.
        spread((0.02 + (far + 0.4) * (1.0 - (1.0 - k) * (1.0 - k))).toFloat())
        return true
    }
}
