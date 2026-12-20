package com.buildplan.preview

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.buildplan.preview.render.Atmosphere
import com.google.android.filament.Engine
import com.google.android.filament.Filament
import com.google.android.filament.Material
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CinematicStartupTest {
    /** Exercise the native texture upload and mip generation, including the packaged material bindings. */
    @Test fun createAndRecreateSkyWithTheDeviceBackend() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        Filament.init()
        val engine = Engine.create()
        fun material(name: String): Material {
            val bytes = assets.open("materials/$name.filamat").use { it.readBytes() }
            val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
            buffer.put(bytes)
            buffer.flip()
            return Material.Builder().payload(buffer, buffer.remaining()).build(engine)
        }
        try {
            val scene = engine.createScene()
            val air = material("atmosphere")
            val deck = material("basin")
            repeat(2) {
                val sky = Atmosphere(engine, scene, air, deck, assets)
                engine.flushAndWait()
                sky.destroy()
            }
            engine.destroyMaterial(deck)
            engine.destroyMaterial(air)
            engine.destroyScene(scene)
        } finally {
            engine.destroy()
        }
    }
}
