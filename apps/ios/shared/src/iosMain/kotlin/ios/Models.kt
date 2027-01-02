package com.buildplan.ios
import androidx.lifecycle.ViewModel
import com.buildplan.preview.ui.*
import com.buildplan.preview.ui.sketch.SketchViewModel
import kotlin.reflect.KClass
object Models {
    private val kept = HashMap<KClass<*>, ViewModel>()
    fun of(k: KClass<*>): ViewModel = kept.getOrPut(k) {
        val app = android.content.Context.one
        when (k) {
            PreviewViewModel::class -> PreviewViewModel(app); AnalyzerViewModel::class -> AnalyzerViewModel(app); ProgressViewModel::class -> ProgressViewModel(app)
            CostsViewModel::class -> CostsViewModel(app); CareViewModel::class -> CareViewModel(app); PhotosViewModel::class -> PhotosViewModel(app)
            KeptViewModel::class -> KeptViewModel(app); SketchViewModel::class -> SketchViewModel(app)
            else -> error("no model $k")
        }
    }
}
