package com.buildplan.preview.ui

import android.graphics.Canvas as AndroidCanvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

internal val LocalHouseBackdrop = staticCompositionLocalOf<HouseBackdrop?> { null }

class LiquidGlass internal constructor(internal val backdrop: HouseBackdrop) {
    internal var inWindow by mutableStateOf(Offset.Unspecified)
    internal val filter = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlassFilter() else null
}

@Composable
fun rememberLiquidGlass(enabled: Boolean = true): LiquidGlass? {
    val backdrop = LocalHouseBackdrop.current ?: return null
    return if (enabled) remember(backdrop) { LiquidGlass(backdrop) } else null
}

fun Modifier.placeLiquid(glass: LiquidGlass?): Modifier =
    if (glass == null) this else onGloballyPositioned { glass.inWindow = it.positionInWindow() }

internal fun Outline.cornerPx(): Float = when (this) {
    is Outline.Rounded -> roundRect.topLeftCornerRadius.x
    else -> 0f
}

/** One padded, half-resolution GPU layer per visible pane. The rounded clip is applied after filtering. */
@RequiresApi(Build.VERSION_CODES.S)
internal class GlassFilter {
    private val node = RenderNode("BuildApp glass")
    private val lens = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LiveLens() else null
    private var sample: Sample? = null

    private data class Sample(val offset: Offset, val width: Int, val height: Int, val pad: Int)
    private data class Effect(val width: Float, val height: Float, val corner: Float, val radius: Float, val pad: Int)

    private var effect: Effect? = null
    private var gaussian: RenderEffect? = null

    fun draw(canvas: AndroidCanvas, source: RenderNode, offset: Offset, width: Float, height: Float, corner: Float, radius: Float, band: Float) {
        val w = width * FILTER_SCALE
        val h = height * FILTER_SCALE
        val blur = radius * FILTER_SCALE
        val pad = ceil(blur * 3f).toInt()
        val region = Sample(offset, ceil(w).toInt() + pad * 2, ceil(h).toInt() + pad * 2, pad)
        if (sample != region || !node.hasDisplayList()) {
            node.setPosition(0, 0, region.width, region.height)
            val recording = node.beginRecording()
            try {
                recording.translate(pad - offset.x * FILTER_SCALE, pad - offset.y * FILTER_SCALE)
                recording.scale(FILTER_SCALE, FILTER_SCALE)
                recording.drawRenderNode(source)
            } finally {
                node.endRecording()
            }
            sample = region
        }

        val next = Effect(w, h, corner * FILTER_SCALE, blur, pad)
        if (effect != next) {
            val blurEffect = gaussian?.takeIf { effect?.radius == blur }
                ?: RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP).also { gaussian = it }
            val refraction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                lens?.effect(w, h, next.corner, band * FILTER_SCALE, pad)
            } else null
            node.setRenderEffect(if (refraction == null) blurEffect else RenderEffect.createChainEffect(refraction, blurEffect))
            effect = next
        }

        val saved = canvas.save()
        try {
            canvas.scale(1f / FILTER_SCALE, 1f / FILTER_SCALE)
            canvas.translate(-pad.toFloat(), -pad.toFloat())
            canvas.drawRenderNode(node)
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private companion object {
        const val FILTER_SCALE = 0.5f
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LiveLens {
    private var enabled = true
    private val shader by lazy { RuntimeShader(LENS_AGSL) }

    fun effect(width: Float, height: Float, corner: Float, band: Float, padding: Int): RenderEffect? {
        if (!enabled || band <= 0f) return null
        return try {
            shader.setFloatUniform("size", width, height)
            shader.setFloatUniform("corner", corner)
            shader.setFloatUniform("band", band)
            shader.setFloatUniform("padding", padding.toFloat())
            shader.setFloatUniform("strength", LensMath.STRENGTH)
            shader.setFloatUniform("chroma", LensMath.CHROMA)
            RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
        } catch (e: IllegalArgumentException) {
            enabled = false
            Log.w("BuildPlanGlass", "Refraction shader unavailable, using GPU blur", e)
            null
        }
    }
}

internal fun DrawScope.drawLiveGlass(glass: LiquidGlass?, corner: Float): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || glass == null || size.minDimension <= 1f) return false
    val canvas = drawContext.canvas.nativeCanvas
    if (!canvas.isHardwareAccelerated || glass.inWindow == Offset.Unspecified) return false
    val filter = glass.filter ?: return false
    val source = glass.backdrop.sourceFor(glass.inWindow) ?: return false
    val radius = 5.dp.toPx()
    val band = LensMath.band(size.width, size.height, corner, 14.dp.toPx())
    filter.draw(canvas, source, glass.inWindow - glass.backdrop.origin, size.width, size.height, corner, radius, band)
    return true
}

internal const val LENS_AGSL = """
uniform shader backdrop;
uniform float2 size;
uniform float padding;
uniform float corner;
uniform float band;
uniform float strength;
uniform float chroma;

half4 main(float2 xy) {
    float2 h = size * 0.5;
    float2 p = xy - float2(padding) - h;
    float2 s = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    float2 q = abs(p) - (h - float2(corner));
    float2 n;
    float d;
    if (q.x > 0.0 && q.y > 0.0) {
        float len = length(q);
        n = s * q / len;
        d = len - corner;
    } else {
        n = q.x >= q.y ? float2(s.x, 0.0) : float2(0.0, s.y);
        d = max(q.x, q.y) - corner;
    }
    float depth = -d;
    float shift = 0.0;
    if (band > 0.0 && depth < band) {
        float k = 1.0 - max(depth, 0.0) / band;
        shift = strength * band * k * k;
    }
    half4 g = backdrop.eval(xy - n * shift);
    half r = backdrop.eval(xy - n * shift * (1.0 + chroma)).r;
    half b = backdrop.eval(xy - n * shift * (1.0 - chroma)).b;
    return half4(r, g.g, b, 1.0);
}
"""

/** The rim's light from the top left: bright at the top-left, a faint glint back at the bottom right. */
private val RimLight = arrayOf(
    0f to Color(0xC2FFFFFF),
    0.35f to Color(0x2EFFFFFF),
    0.62f to Color(0x10FFFFFF),
    1f to Color(0x66FFFFFF),
)

/** The fringe below API 33 (no per-pixel channels there): a faint cool-to-warm line just inside the rim. */
private val Fringe = arrayOf(
    0f to Color(0x387FD8FF),
    0.5f to Color(0x00FFFFFF),
    1f to Color(0x38FFB25C),
)

/**
 * The liquid glass's light, drawn over the content at [alpha]: a bright hairline rim lit from the top left, a soft
 * bevel glow just inside it, and (below API 33) the coloured fringe line. All of it within a few dp of the edge, where
 * no words stand.
 */
internal fun DrawScope.drawLiquidRim(outline: Outline, alpha: Float) {
    if (alpha <= 0f) return
    val diagonal = { stops: Array<Pair<Float, Color>> -> Brush.linearGradient(*stops, start = Offset.Zero, end = Offset(size.width, size.height)) }
    val rim = diagonal(RimLight)
    // a stroke centred on the clipped edge shows its inner half
    drawOutline(outline, rim, style = Stroke(width = 6.dp.toPx()), alpha = alpha * 0.22f)
    drawOutline(outline, rim, style = Stroke(width = 2.5.dp.toPx()), alpha = alpha)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        drawOutline(outline, diagonal(Fringe), style = Stroke(width = 5.dp.toPx()), alpha = alpha)
    }
}
