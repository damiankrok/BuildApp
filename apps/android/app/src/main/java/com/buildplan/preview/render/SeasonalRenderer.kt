package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.SeasonalDetails
import com.buildplan.preview.presentation.SkyCondition
import com.buildplan.preview.scene.ViewerState
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.Scene

/** Upload snow only on first snowfall. Subsequent switches just change scene membership. */
internal class SeasonalRenderer(
    data: SeasonalDetails, private val engine: Engine, private val scene: Scene, private val material: Material,
) {
    private inner class Detail(val id: String, val points: List<Vec3>, val snow: Boolean) {
        var mesh: StaticSurface? = null
        var visible = false
        fun show(active: Boolean) {
            if (visible == active || points.isEmpty()) return
            val batch = mesh ?: (if (snow) staticTriangles(engine,material,points,0.80f,0.87f,0.93f,0f)
                else staticTriangles(engine,material,points,0.042f,0.057f,0.078f,0.43f)).also { mesh = it }
            if (active) scene.addEntity(batch.entity) else scene.removeEntity(batch.entity)
            visible = active
        }
    }
    private val batches = data.snow.map { Detail(it.key,it.value,true) } + data.guards.map { Detail(it.key,it.value,false) }

    fun sync(state: ViewerState, shown: Set<String>, moving: Set<String>) {
        val snow = state.presentation == PresentationMode.CINEMATIC && state.weather.sky == SkyCondition.SNOW
        for (b in batches) b.show((!b.snow || snow) && state.construction == null && !state.isIsolating &&
            !state.presentation.seeThrough && b.id in shown && b.id !in moving)
    }

    fun destroy() {
        for (b in batches) {
            b.show(false)
            b.mesh?.destroy(engine)
        }
    }
}
