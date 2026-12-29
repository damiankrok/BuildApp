package com.buildplan.preview.render

import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.ToneMapper

/**
 * The one place a grading is built (1432). Its table is worked out from the tone curve by the processor, which takes
 * long enough for a garbage collection to fall into it — and Filament's builder remembers the curve only as an address.
 * With nothing in Kotlin holding it either, the collection freed the curve while it was being read and the app fell.
 */
internal object Gradings {
    @Volatile private var held: Any? = null

    fun build(engine: Engine, curve: ToneMapper, grade: ColorGrading.Builder.() -> Unit = {}): ColorGrading {
        val builder = ColorGrading.Builder()
        held = arrayOf<Any>(curve, builder)
        try {
            return builder.toneMapper(curve).apply(grade).build(engine)
        } finally {
            held = null
        }
    }
}
