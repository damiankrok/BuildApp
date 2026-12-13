package com.buildplan.preview

import com.buildplan.preview.presentation.HalfFloat
import com.buildplan.preview.render.uploadCubemapLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class HdrCubemapUploadTest {
    @Test fun everyUploadFitsTheAndroidDescriptorAndPreservesAllSixFaces() {
        for ((size, levels) in listOf(128 to 5, 64 to 4, 128 to 1)) {
            for (level in 0 until levels) {
                val side = size shr level
                val source = FloatArray(6 * side * side * 4) { ((it % 257) - 128).toFloat() }
                var rows = 0
                uploadCubemapLevel(level, side, source) { y, height, pixels ->
                    assertEquals(rows, y)
                    rows += height
                    val nativeHeight = maxOf(1, height shr level)
                    assertEquals(6 * side * nativeHeight * 8, pixels.remaining())
                    val shorts = pixels.asShortBuffer()
                    for (face in 0 until 6) {
                        val start = (face * side + y) * side * 4
                        for (i in start until start + height * side * 4) {
                            assertEquals(HalfFloat.of(source[i]), shorts.get())
                        }
                    }
                    assertEquals(0, shorts.remaining())
                }
                assertEquals(side, rows)
            }
        }
    }
}
