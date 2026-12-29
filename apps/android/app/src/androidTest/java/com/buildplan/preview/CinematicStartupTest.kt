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
    /** Upload the cloud deck, the rocks and the Moon with the packaged materials, twice, on the device backend. */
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
            val deck = material("sea")
            val stone = material("rock")
            val leaf = material("leaves")
            repeat(2) {
                val pictures = com.buildplan.preview.render.WorldPictures(engine)
                val paint = com.buildplan.preview.render.WaterPaint(engine, pictures) { material(it.removePrefix("materials/").removeSuffix(".filamat")) }
                val sky = Atmosphere(engine, scene, air, deck, stone, leaf, pictures, paint, ::material)
                engine.flushAndWait()
                sky.destroy()
                paint.destroy()
                pictures.destroy()
            }
            engine.destroyMaterial(leaf)
            engine.destroyMaterial(stone)
            engine.destroyMaterial(deck)
            engine.destroyMaterial(air)
            engine.destroyScene(scene)
        } finally {
            engine.destroy()
        }
    }
}
