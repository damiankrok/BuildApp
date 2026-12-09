package com.buildplan.preview.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * K1.8: the workspace's one glass recipe — liquid glass over the house (OWNER on APK 1393: "like Apple's").
 *
 * Every pane over the house (the house pill, the counter, the header capsule, the dock and its panels, the "+" and its
 * menu, the cost card) is drawn by [matteGlass] with a [LiquidGlass]: one shared frosted copy of the house
 * ([HouseBackdrop]), seen through the pane's own lens, under a tint as clear as what lies under that pane allows.
 * Layers, bottom to top:
 *  1. the frosted house through the lens ([LensMath]): clear in the middle, magnified and bent along the rim, the
 *     colour channels a hair apart at the rim (API 33+: an AGSL shader per pixel; API 26–32: a bitmap mesh, with the
 *     fringe drawn as a faint coloured line instead — see [drawLiquidBackdrop]);
 *  2. the milk ([Palette.GlassMilk]) and the adaptive graphite tint ([GlassRecipe]): words keep 7:1 / 4.5:1;
 *  3. the content;
 *  4. the light: a bright thin rim catching the light from the top left, its far edge glinting back at the bottom
 *     right, and a soft bevel glow just inside it ([drawLiquidRim]). Nothing over the middle — no grain, no sheen.
 * The soft depth outside the pane and its dark contact hairline stay ([matteGlass]).
 *
 * A pane over another pane (the card over the cost list, the notice) is the opaque glass: it takes no [LiquidGlass].
 */
@Stable
class LiquidGlass internal constructor(internal val backdrop: HouseBackdrop) {
    /** Where the pane's top-left stands in the window (set by [placeLiquid]); a state, so the lens follows a move. */
    var inWindow by mutableStateOf(Offset.Zero)
        internal set

    /** How far the frost has faded in (it arrives a moment after the pane: one copy, frosted off the main thread). */
    internal var fade: () -> Float = { 1f }

    internal val cache = LensCache()

    /** The current frosted copy, or null (then the pane is the plain matte glass). */
    val house: FrostedHouse? get() = backdrop.frosted
}

/**
 * The pane's [LiquidGlass], bound to the workspace's backdrop; null where there is no house (or [enabled] is false: a
 * pane over another pane). The frost fades in over [FROST_IN_MS] when the first copy arrives (a cut with reduced
 * motion).
 */
@Composable
fun rememberLiquidGlass(enabled: Boolean = true): LiquidGlass? {
    val backdrop = LocalHouseBackdrop.current ?: return null
    if (!enabled) return null
    val motion = LocalMotionPolicy.current
    val glass = remember(backdrop) { LiquidGlass(backdrop) }
    val hasCopy by remember(backdrop) { derivedStateOf { backdrop.frosted != null } }
    val fade = remember { Animatable(if (hasCopy) 1f else 0f) }
    LaunchedEffect(hasCopy) {
        val to = if (hasCopy) 1f else 0f
        if (motion.reduced || to == 0f) fade.snapTo(to) else fade.animateTo(to, tween(FROST_IN_MS))
    }
    glass.fade = { fade.value }
    return glass
}

/** Keep [glass] told where its pane stands in the window. */
fun Modifier.placeLiquid(glass: LiquidGlass?): Modifier =
    if (glass == null) this else onGloballyPositioned { glass.inWindow = it.positionInWindow() }

/** The corner radius of an outline, in pixels (0 for a rectangle or a free shape). */
internal fun Outline.cornerPx(): Float = when (this) {
    is Outline.Rounded -> roundRect.topLeftCornerRadius.x
    else -> 0f
}

/** The rim's band of refraction, in dp: wide enough to read as a thick slab's edge, held within the corner. */
private val LENS_BAND = 14.dp

/** About how far apart the mesh's vertices stand (API 26–32). */
private val MESH_CELL = 4.dp

/**
 * Draws the frosted house through the pane's lens, at [alpha], then the milk. API 33+: one AGSL shader evaluates the
 * lens per pixel, with the red and blue channels refracted a little more and less than green (the rim's colour
 * fringe). Below API 33: the crop of the copy under the pane is drawn as a bitmap mesh whose vertices are placed by
 * the inverse lens ([LensMath.meshVertices]) — the same bend, interpolated between vertices about [MESH_CELL] apart;
 * the fringe is a faint coloured line drawn with the rim ([drawLiquidRim]).
 */
internal fun DrawScope.drawLiquidBackdrop(house: FrostedHouse, glass: LiquidGlass, corner: Float, alpha: Float) {
    if (alpha <= 0f || size.width <= 1f || size.height <= 1f) return
    val band = LensMath.band(size.width, size.height, corner, LENS_BAND.toPx())
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && LensShader.usable) {
        drawLensShader(house, glass, corner, band, alpha)
    } else {
        drawLensMesh(house, glass, corner, band, alpha)
    }
    drawRect(Palette.GlassMilk, alpha = alpha)
}

/** What a pane keeps between frames: its mesh (and the crop it was made for) or its shader. */
internal class LensCache {
    var key: Any? = null
    var crop: Bitmap? = null
    var cropHouse: FrostedHouse? = null
    var cropRect: IntArray? = null
    var verts: FloatArray = FloatArray(0)
    var cols = 0
    var rows = 0
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    var shader: Any? = null
    var shaderHouse: FrostedHouse? = null
    var bitmapShader: Any? = null
}

private data class MeshKey(val house: FrostedHouse, val crop: List<Int>, val w: Float, val h: Float, val corner: Float, val dx: Float, val dy: Float)

private fun DrawScope.drawLensMesh(house: FrostedHouse, glass: LiquidGlass, corner: Float, band: Float, alpha: Float) {
    val at = glass.inWindow
    val copyRect = house.toCopy(androidx.compose.ui.geometry.Rect(at.x, at.y, at.x + size.width, at.y + size.height))
    val l = floor(copyRect.left).toInt().coerceIn(0, house.width - 1)
    val t = floor(copyRect.top).toInt().coerceIn(0, house.height - 1)
    val r = ceil(copyRect.right).toInt().coerceIn(l + 1, house.width)
    val b = ceil(copyRect.bottom).toInt().coerceIn(t + 1, house.height)
    val cache = glass.cache
    val cropKey = listOf(l, t, r, b)
    if (cache.cropHouse !== house || cache.cropRect?.toList() != cropKey) {
        cache.crop = Bitmap.createBitmap(house.bitmap, l, t, r - l, b - t)
        cache.cropHouse = house
        cache.cropRect = intArrayOf(l, t, r, b)
    }
    val crop = cache.crop ?: return
    // where the crop's top-left lies in the pane's own pixels, and its size there
    val dx = l * house.scaleX + house.origin.x - at.x
    val dy = t * house.scaleY + house.origin.y - at.y
    val key = MeshKey(house, cropKey, size.width, size.height, corner, dx, dy)
    if (cache.key != key) {
        val cw = (r - l) * house.scaleX
        val ch = (b - t) * house.scaleY
        val cell = MESH_CELL.toPx()
        cache.cols = LensMath.cells(cw, cell)
        cache.rows = LensMath.cells(ch, cell)
        cache.verts = LensMath.meshVertices(size.width, size.height, corner, band, dx, dy, cw, ch, cache.cols, cache.rows)
        cache.key = key
    }
    cache.paint.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
    drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(crop, cache.cols, cache.rows, cache.verts, 0, null, 0, cache.paint) }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun DrawScope.drawLensShader(house: FrostedHouse, glass: LiquidGlass, corner: Float, band: Float, alpha: Float) {
    val cache = glass.cache
    val shader = (cache.shader as? RuntimeShader) ?: LensShader.create()?.also { cache.shader = it } ?: return drawLensMesh(house, glass, corner, band, alpha)
    val bitmapShader = if (cache.shaderHouse === house) cache.bitmapShader as BitmapShader else {
        BitmapShader(house.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }.also {
            cache.bitmapShader = it
            cache.shaderHouse = house
        }
    }
    val at = glass.inWindow
    // the copy's pixels → the pane's own pixels
    bitmapShader.setLocalMatrix(
        Matrix().apply {
            setScale(house.scaleX, house.scaleY)
            postTranslate(house.origin.x - at.x, house.origin.y - at.y)
        },
    )
    shader.setInputShader("backdrop", bitmapShader)
    shader.setFloatUniform("size", size.width, size.height)
    shader.setFloatUniform("corner", LensMath.corner(size.width, size.height, corner))
    shader.setFloatUniform("band", band)
    shader.setFloatUniform("strength", LensMath.STRENGTH)
    shader.setFloatUniform("chroma", LensMath.CHROMA)
    drawRect(ShaderBrush(shader), alpha = alpha)
}

/**
 * The AGSL lens, once compiled: a device whose runtime refuses the shader (a driver that cannot compile it) draws every
 * pane with the mesh instead, said once in the log — never a crash, never a blank pane.
 */
internal object LensShader {
    @Volatile
    var usable = true
        private set

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun create(): RuntimeShader? = try {
        RuntimeShader(LENS_AGSL)
    } catch (e: IllegalArgumentException) {
        android.util.Log.w("BuildPlanGlass", "the lens shader was refused, the mesh draws the glass: ${e.message}")
        usable = false
        null
    }
}

/**
 * The lens per pixel, the same arithmetic as [LensMath.refract] (kept in step by LensMathTest's reading of this text):
 * the signed distance to the rounded rectangle and its normal, the rim's shift `A·(1 − x/B)²` inward, red a little
 * further and blue a little less ([LensMath.CHROMA]).
 */
internal const val LENS_AGSL = """
uniform shader backdrop;
uniform float2 size;
uniform float corner;
uniform float band;
uniform float strength;
uniform float chroma;

half4 main(float2 xy) {
    float2 h = size * 0.5;
    float2 p = xy - h;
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
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !LensShader.usable) {
        drawOutline(outline, diagonal(Fringe), style = Stroke(width = 5.dp.toPx()), alpha = alpha)
    }
}

/**
 * The tint laid over the lensed house: its full [color] over the middle, where the words stand, thinning across the
 * rim band towards the edge (to [RIM_TINT_SHARE] of it at the very edge), so the rim — where the lens bends the house
 * and no words stand — is the clearest, brightest part of the pane, as a thick slab's edge is. Drawn as the middle
 * plus a few concentric rings across the band (no step can be seen between rings a few per cent apart).
 */
internal fun DrawScope.drawLiquidTint(outline: Outline, color: Color, corner: Float) {
    val band = LensMath.band(size.width, size.height, corner, LENS_BAND.toPx())
    if (outline !is Outline.Rounded || band < 1f) {
        drawOutline(outline, color)
        return
    }
    val r = LensMath.corner(size.width, size.height, corner)
    val step = band / RIM_TINT_RINGS
    // the middle, inside the band
    drawRoundRect(
        color,
        topLeft = Offset(band, band),
        size = androidx.compose.ui.geometry.Size(size.width - 2 * band, size.height - 2 * band),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius((r - band).coerceAtLeast(0f)),
    )
    for (i in 0 until RIM_TINT_RINGS) {
        // ring i spans depths [i·step, (i+1)·step]; its alpha from the edge's share up to the full tint
        val share = RIM_TINT_SHARE + (1f - RIM_TINT_SHARE) * (i + 0.5f) / RIM_TINT_RINGS
        val mid = (i + 0.5f) * step
        drawRoundRect(
            color.copy(alpha = color.alpha * share),
            topLeft = Offset(mid, mid),
            size = androidx.compose.ui.geometry.Size(size.width - 2 * mid, size.height - 2 * mid),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius((r - mid).coerceAtLeast(0f)),
            style = Stroke(width = step),
        )
    }
}

/** How much of the tint is left at the very edge of the rim band, and in how many rings it thins. */
private const val RIM_TINT_SHARE = 0.35f
private const val RIM_TINT_RINGS = 7

/** The pane's tint over its backdrop: as clear as the brightest frosted channel under it allows ([GlassRecipe]). */
internal fun DrawScope.liquidTint(house: FrostedHouse, glass: LiquidGlass): Color =
    GlassRecipe.tint(house.brightestUnder(glass.inWindow, size.width, size.height))
