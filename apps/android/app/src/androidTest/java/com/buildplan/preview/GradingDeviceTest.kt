package com.buildplan.preview

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.buildplan.preview.render.Gradings
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.Filament
import com.google.android.filament.ToneMapper
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** A garbage collection in the middle of a grading's making must not take the curve it is made from (1432). */
@RunWith(AndroidJUnit4::class)
class GradingDeviceTest {
    /** Tells when the collector let it go. */
    private class Curve(private val gone: AtomicLong) : ToneMapper.ACESLegacy() {
        override fun finalize() {
            gone.set(System.nanoTime())
            super.finalize()
        }
    }

    @Test
    fun aGradingKeepsItsCurveToTheEnd() = assertEquals(0, lostWhileMaking { engine, gone -> Gradings.build(engine, Curve(gone)) })

    /** Of four gradings made with the collector always at work, how many lost their curve before they were done. */
    private fun lostWhileMaking(build: (Engine, AtomicLong) -> ColorGrading): Int {
        var lost = 0
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            Filament.init()
            val engine = Engine.create()
            val going = AtomicBoolean(true)
            val collector = thread {
                while (going.get()) {
                    System.gc()
                    System.runFinalization()
                }
            }
            try {
                repeat(4) {
                    val gone = AtomicLong()
                    val made = build(engine, gone)
                    val done = System.nanoTime()
                    if (gone.get() in 1 until done) lost++
                    engine.destroyColorGrading(made)
                }
            } finally {
                going.set(false)
                collector.join()
                engine.destroy()
            }
        }
        return lost
    }
}
