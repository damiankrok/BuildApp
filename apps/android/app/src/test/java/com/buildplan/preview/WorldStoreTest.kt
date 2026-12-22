package com.buildplan.preview

import com.buildplan.preview.render.PackedMesh
import com.buildplan.preview.render.WorldStore
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs

/** The world shipped in the assets is the one the generators make. After a change to them: `BAKE_WORLD=1 ./gradlew :app:testDebugUnitTest --tests '*WorldStoreTest'`. */
class WorldStoreTest {
    private val file = File("src/main/assets/${WorldStore.PATH}")

    @Test fun theShippedWorldIsWhatTheGeneratorsMake() {
        val made = WorldStore.make()
        if (System.getenv("BAKE_WORLD") == "1") {
            file.parentFile.mkdirs()
            file.outputStream().use(made::write)
        }
        val read = requireNotNull(file.inputStream().use(WorldStore::read))
        for ((a, b) in listOf(made.clouds to read.clouds, made.rocks to read.rocks, made.woods to read.woods)) same(a, b)
        assertArrayEquals(made.clear, read.clear, 1e-6)
        assertArrayEquals(made.tops, read.tops, 1e-4f)
        assertEquals(made.pictures.size, read.pictures.size)
        for ((a, b) in made.pictures.zip(read.pictures)) {
            assertEquals(a.size, b.size)
            assertEquals(a.levels.size, b.levels.size)
            a.levels.zip(b.levels).forEach { (x, y) -> near(x, y) }
        }
    }

    private fun same(a: PackedMesh, b: PackedMesh) {
        assertEquals(a.vertexCount, b.vertexCount)
        assertEquals(a.wide, b.wide)
        assertEquals(a.pictured, b.pictured)
        assertArrayEquals(a.starts, b.starts)
        for (k in 0 until a.parts) assertArrayEquals(a.boxes[k], b.boxes[k], 1e-4f)
        assertEquals(a.indices, b.indices)
        val p = a.positions.asFloatBuffer(); val q = b.positions.asFloatBuffer()
        assertEquals(p.remaining(), q.remaining())
        for (i in 0 until p.remaining()) assertEquals(p[i], q[i], 1e-3f)
        assertEquals(a.attributes.remaining(), b.attributes.remaining())
    }

    /** Another machine's rounding may move a value by one, nothing more. */
    private fun near(a: ByteBuffer, b: ByteBuffer) {
        assertEquals(a.remaining(), b.remaining())
        for (i in 0 until a.remaining()) if (abs((a[i].toInt() and 255) - (b[i].toInt() and 255)) > 1) fail("byte $i: ${a[i]} is not ${b[i]}")
    }
}
