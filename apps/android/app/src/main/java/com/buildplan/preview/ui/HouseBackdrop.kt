package com.buildplan.preview.ui

import android.graphics.RenderNode
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import kotlin.math.roundToInt

/** The viewport's shared display list, including its TextureView's current GPU texture. */
@RequiresApi(Build.VERSION_CODES.S)
internal class HouseBackdrop {
    private val source = RenderNode("BuildApp house")
    var origin by mutableStateOf(Offset.Unspecified)
        private set

    fun sourceFor(pane: Offset): RenderNode? {
        if (origin == Offset.Unspecified || !source.hasDisplayList()) return null
        val at = pane - origin
        // The pane can slide beyond the viewport during a dismissal.
        return source.takeIf { at.x < source.width && at.y < source.height }
    }

    fun recordViewport(modifier: Modifier): Modifier = modifier
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawWithContent {
            val target = drawContext.canvas.nativeCanvas
            val width = size.width.roundToInt()
            val height = size.height.roundToInt()
            if (!target.isHardwareAccelerated || width <= 0 || height <= 0) {
                drawContent()
            } else {
                source.setPosition(0, 0, width, height)
                val recording = source.beginRecording()
                try {
                    recording.drawColor(Palette.Ground.toArgb())
                    draw(this, layoutDirection, Canvas(recording), size) { this@drawWithContent.drawContent() }
                } finally {
                    source.endRecording()
                }
                target.drawRenderNode(source)
            }
        }

    fun release() {
        source.discardDisplayList()
        origin = Offset.Unspecified
    }
}
