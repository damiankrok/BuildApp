package com.buildplan.preview.ui.brand

import android.graphics.BlurMaskFilter
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.min

/**
 * What the mark looks like in one frame: the house's scale about [pivot] and alpha, and the roof — null at rest
 * (the logo exactly), or the roof's centre line as points in the art's coordinates while it moves. [roofGlow]
 * is the warm light around a moving roof (0 at rest).
 */
class BrandMarkPose(
    val houseScale: Float = 1f,
    val houseAlpha: Float = 1f,
    val roofLine: List<Offset>? = null,
    val roofAlpha: Float = 1f,
    val roofGlow: Float = 0f,
    val roofRestDetail: Float = 1f,
    val loadFraction: Float? = null,
)

/** The art's paths, parsed once. */
private object BrandMarkPaths {
    val paths: Map<String, Path> = BrandMarkArt.layers.associate { layer ->
        layer.id to PathParser().parsePathString(layer.d).toPath().apply { if (layer.evenOdd) fillType = PathFillType.EvenOdd }
    }
}

/**
 * Draw the brand mark so the art box [box] (left, top, right, bottom, in the art's coordinates) fills this scope,
 * centred. Every layer is drawn from the vector table: crisp at any size.
 */
fun DrawScope.drawBrandMark(pose: BrandMarkPose, box: FloatArray, pivot: Offset) {
    val bw = box[2] - box[0]
    val bh = box[3] - box[1]
    val s = min(size.width / bw, size.height / bh)
    val ox = (size.width - bw * s) / 2f - box[0] * s
    val oy = (size.height - bh * s) / 2f - box[1] * s
    withTransform({
        translate(ox, oy)
        scale(s, s, Offset.Zero)
    }) {
        withTransform({ scale(pose.houseScale, pose.houseScale, pivot) }) {
            for (layer in BrandMarkArt.layers) {
                if (layer.id in BrandMarkArt.ROOF_LAYERS) continue
                val progress = pose.loadFraction
                if (progress != null && layer.id.startsWith("bar") && layer.id != "barTrack") {
                    if (progress > 0f) {
                        // The original fill spans 406 art units. The inside of the track spans 546.
                        val width = (546f * progress).coerceIn(0f,546f)
                        withTransform({ scale(width / 406f, 1f, Offset(354f,856f)) }) {
                            drawLayer(layer, BrandMarkPaths.paths.getValue(layer.id), pose.houseAlpha)
                        }
                    }
                } else drawLayer(layer, BrandMarkPaths.paths.getValue(layer.id), pose.houseAlpha)
            }
        }
        drawRoof(pose)
    }
}

private fun DrawScope.drawRoof(pose: BrandMarkPose) {
    val line = pose.roofLine
    if (line == null) {
        for (layer in BrandMarkArt.layers) if (layer.id in BrandMarkArt.ROOF_LAYERS) drawLayer(layer, BrandMarkPaths.paths.getValue(layer.id), pose.roofAlpha)
        return
    }
    val path = Path().apply {
        moveTo(line[0].x, line[0].y)
        for (i in 1 until line.size) lineTo(line[i].x, line[i].y)
    }
    val w = BrandMarkArt.ROOF_WIDTH
    val byId = BrandMarkArt.layers.associateBy { it.id }
    // The roof's own shadow and shade go with it while it is still near the house, and fade as it lifts.
    val detail = pose.roofRestDetail
    if (detail > 0f) {
        byId["roofShadow"]?.let { drawBlurred(path, it.stroke ?: Color.Black, w, it.opacity * detail * pose.roofAlpha, it.blur, Offset(0f, 12f)) }
    }
    if (pose.roofGlow > 0f) {
        drawBlurred(path, GlowWarm, w * 1.5f, 0.55f * pose.roofGlow * pose.roofAlpha, 22f, Offset.Zero)
    }
    val roof = byId.getValue("roof")
    drawPath(path, brushOf(roof.strokeGradient) ?: SolidWhite, alpha = pose.roofAlpha, style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    if (detail > 0f) {
        byId["roofShade"]?.let {
            val shade = Path().apply { addPath(path, Offset(0f, 22f)) }
            drawPath(shade, it.stroke ?: Color.Gray, alpha = it.opacity * detail * pose.roofAlpha, style = Stroke(width = it.strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private fun DrawScope.drawLayer(layer: BrandMarkArt.Layer, path: Path, alpha: Float) {
    val a = layer.opacity * alpha
    if (a <= 0f) return
    val clip = layer.clip?.let { BrandMarkPaths.paths[it] }
    val draw: DrawScope.() -> Unit = {
        if (layer.blur > 0f) {
            val color = layer.stroke ?: layer.fill ?: Color.Black
            drawBlurred(path, color, if (layer.stroke != null) layer.strokeWidth else -1f, a, layer.blur, Offset.Zero, layer.roundCap)
        } else {
            val fill = brushOf(layer.fillGradient) ?: layer.fill?.let { SolidColor(it) }
            if (fill != null) drawPath(path, fill, alpha = a, style = Fill)
            val stroke = brushOf(layer.strokeGradient) ?: layer.stroke?.let { SolidColor(it) }
            if (stroke != null) {
                drawPath(path, stroke, alpha = a, style = Stroke(width = layer.strokeWidth, cap = if (layer.roundCap) StrokeCap.Round else StrokeCap.Butt, join = StrokeJoin.Round))
            }
        }
    }
    if (clip != null) clipPath(clip) { draw() } else draw()
}

/**
 * A soft layer (a shadow, the warm light): a Gaussian blur where the canvas can (API 28+ with hardware drawing);
 * on older phones the same light as a few widening, fading passes — never a hard line.
 */
private fun DrawScope.drawBlurred(path: Path, color: Color, strokeWidth: Float, alpha: Float, blur: Float, offset: Offset, roundCap: Boolean = true) {
    val shifted = if (offset == Offset.Zero) path else Path().apply { addPath(path, offset) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        drawIntoCanvas { canvas ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f)).toArgb()
                maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
                if (strokeWidth > 0f) {
                    style = android.graphics.Paint.Style.STROKE
                    this.strokeWidth = strokeWidth
                    strokeCap = if (roundCap) android.graphics.Paint.Cap.ROUND else android.graphics.Paint.Cap.BUTT
                    strokeJoin = android.graphics.Paint.Join.ROUND
                }
            }
            canvas.nativeCanvas.drawPath(shifted.asAndroidPath(), paint)
        }
    } else {
        for (k in 0 until FALLBACK_PASSES) {
            val t = (k + 1f) / FALLBACK_PASSES
            val a = alpha * (1f - t) * 2f / FALLBACK_PASSES
            if (strokeWidth > 0f) {
                drawPath(shifted, color, alpha = a, style = Stroke(width = strokeWidth + blur * 2f * t, cap = if (roundCap) StrokeCap.Round else StrokeCap.Butt, join = StrokeJoin.Round))
            } else {
                drawPath(shifted, color, alpha = a, style = Stroke(width = blur * 2f * t, join = StrokeJoin.Round))
                if (k == 0) drawPath(shifted, color, alpha = alpha * 0.5f, style = Fill)
            }
        }
    }
}

private val gradientBrushes = HashMap<String, Brush>()

private fun brushOf(name: String?): Brush? {
    if (name == null) return null
    return gradientBrushes.getOrPut(name) {
        val g = BrandMarkArt.gradients.getValue(name)
        Brush.linearGradient(colorStops = g.stops.toTypedArray(), start = Offset(g.x1, g.y1), end = Offset(g.x2, g.y2))
    }
}

private val SolidWhite: Brush = SolidColor(Color.White)
private val GlowWarm = Color(0xFFFFA51F)
private const val FALLBACK_PASSES = 5
