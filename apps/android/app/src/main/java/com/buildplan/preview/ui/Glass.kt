package com.buildplan.preview.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.random.Random

/** The same daylight decision travels with the model, including its statistics. */
internal val LocalSceneBright = staticCompositionLocalOf { true }
internal val LocalBrightGlass = staticCompositionLocalOf { false }

@Composable
internal fun glassInk() = if (LocalBrightGlass.current) Palette.GlassInk else Palette.Ink

@Composable
internal fun glassMuted() = if (LocalBrightGlass.current) Palette.GlassMuted else Palette.InkMutedOnGlass

@Composable
internal fun glassAccent() = if (LocalBrightGlass.current) Palette.GlassAccent else Palette.Accent

// Android popups live in a separate window without the model texture.
@Composable internal fun glassPopup() = if (LocalBrightGlass.current) Palette.GlassReading.copy(alpha = 0.98f) else Palette.Sheet
@Composable internal fun glassWash() = if (LocalBrightGlass.current) Palette.GlassAction.copy(alpha = 0.13f) else Palette.AccentWash
@Composable internal fun glassLine() = glassInk().copy(alpha = 0.14f)
@Composable internal fun glassFill() = glassInk().copy(alpha = 0.065f)
@Composable internal fun glassAction() = if (LocalBrightGlass.current) Palette.GlassAction else Palette.Accent
@Composable internal fun glassOnAction() = if (LocalBrightGlass.current) Color.White else Palette.OnAccent
@Composable internal fun glassError() = if (LocalBrightGlass.current) Color(0xff842619) else Palette.Error

/** Glass with an optional live filter over the 3D viewport. Content stays sharp above the filter. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.panel),
    tint: Color = Palette.Glass,
    rim: Boolean = true,
    depth: Dp = Depth.tile,
    /**
     * K1.8: liquid glass over the house ([LiquidGlass]) where the workspace provides its backdrop. False for a pane
     * that stands over another pane (glass is a one-layer material) or must be opaque (the undo notice).
     */
    liquid: Boolean = true,
    bright: Boolean = false,
    reading: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = rememberLiquidGlass(liquid)
    Box(
        modifier = modifier
            .panelLens()
            .solidToFinger()
            .placeLiquid(glass)
            .matteGlass(shape, { if (!bright) tint else if (reading) Palette.GlassReading else Palette.GlassLight }, rim, { depth }, liquid = glass, clearFinish = { bright }),
    ) {
        LensControls { CompositionLocalProvider(LocalBrightGlass provides bright) { content() } }
    }
}

/**
 * The glass itself as a modifier, for a surface whose shape changes while it
 * is drawn (a dock tile growing into its panel): the shape is read at draw
 * time, so a morphing corner radius needs no new modifier per frame.
 */
fun Modifier.matteGlass(shape: Shape, tint: Color = Palette.Glass, rim: Boolean = true, depth: Dp = Depth.tile): Modifier =
    matteGlass(shape, { tint }, rim, { depth })

/**
 * The glass with its tint and depth read at draw time: a tile's light glass thickening, and floating higher,
 * as it grows into a panel that carries text.
 *
 * Layers, bottom to top (round D): a soft depth outside the shape; a 1 dp dark contact hairline round the
 * edge, so the glass stays a separate object over the palest wall; the frosted tint; a diagonal sheen from
 * the top start; the fixed grain; the content; and a bevel — a light stroke over the top 24 dp only, the edge
 * catching the light, fading to nothing down the sides.
 *
 * The GPU filter is drawn before the tint and content. Light chrome uses a thin finish in both rendering modes.
 */
fun Modifier.matteGlass(
    shape: Shape,
    tint: () -> Color,
    rim: Boolean = true,
    depth: () -> Dp = { Depth.tile },
    liquid: LiquidGlass? = null,
    clearFinish: () -> Boolean = { false },
): Modifier =
    this
        .softDepth(shape) { if (clearFinish()) depth() * 0.5f else depth() }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val hairline = 1.dp.toPx()
            onDrawBehind {
                // Outside the clip: half of a 2 dp stroke lands outside the glass, a 1 dp dark line round it.
                if (rim) drawOutline(outline, Palette.GlassContact, style = Stroke(width = hairline * 2), alpha = if (clearFinish()) 0.4f else 1f)
            }
        }
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val sheen = Brush.linearGradient(
                0f to Palette.GlassSheen,
                1f to Color.Transparent,
                start = Offset.Zero,
                end = Offset(size.width * 0.6f, size.height.coerceAtMost(220.dp.toPx()) * 0.9f),
            )
            val bevelHeight = 24.dp.toPx()
            val bevel = Brush.verticalGradient(0f to Palette.GlassRimHigh, 1f to Color.Transparent, startY = 0f, endY = bevelHeight)
            val rimWidth = 1.dp.toPx()
            val corner = outline.cornerPx()
            onDrawWithContent {
                val live = drawLiveGlass(liquid, corner)
                val clean = live || clearFinish()
                drawOutline(outline, tint())
                if (!clean) {
                    drawOutline(outline, sheen)
                    drawOutline(outline, GrainBrush, alpha = GRAIN_ALPHA)
                }
                drawContent()
                if (rim) {
                    if (clean) {
                        drawLiquidRim(outline, 1f)
                    } else {
                        drawOutline(outline, Palette.GlassRimLow, style = Stroke(width = rimWidth * 2))
                        drawOutline(outline, bevel, style = Stroke(width = rimWidth * 2))
                    }
                }
            }
        }

/**
 * A soft shadow under the shape, drawn only outside it: rings of falling
 * alpha, offset a little downwards, so the glass seems to float above the
 * house without the shadow showing through its own tint.
 */
private fun Modifier.softDepth(shape: Shape, depth: () -> Dp): Modifier = drawBehind {
    val spread = depth().toPx()
    if (spread <= 0f) return@drawBehind
    val outline = shape.createOutline(size, layoutDirection, this)
    val inside = Path().apply { addOutline(outline) }
    val drop = spread * DEPTH_DROP
    val corner = when (outline) {
        is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
        else -> 0f
    }
    clipPath(inside, ClipOp.Difference) {
        for (i in 1..DEPTH_RINGS) {
            val grow = spread * i / DEPTH_RINGS
            drawRoundRect(
                color = Palette.GlassShadow,
                topLeft = Offset(-grow, -grow + drop),
                size = Size(size.width + grow * 2, size.height + grow * 2),
                cornerRadius = CornerRadius(corner + grow),
                alpha = DEPTH_ALPHA / DEPTH_RINGS * (DEPTH_RINGS - i + 1) / DEPTH_RINGS * 2f,
            )
        }
    }
}

private fun Path.addOutline(outline: Outline) {
    when (outline) {
        is Outline.Rectangle -> addRect(outline.rect)
        is Outline.Rounded -> addRoundRect(outline.roundRect)
        is Outline.Generic -> addPath(outline.path)
    }
}

/** How many rings the depth is drawn with, and how dark it is at the shape's edge. */
private const val DEPTH_RINGS = 4

/** How far the depth drops below the glass, as a share of its spread (the touch lens keeps room for it). */
internal const val DEPTH_DROP = 0.4f
private const val DEPTH_ALPHA = 0.32f

/** The grain's strength: felt, not seen. */
private const val GRAIN_ALPHA = 0.07f

/**
 * A fixed, seeded tile of fine noise, made once per process and repeated
 * across every piece of glass: the frosting is the same everywhere and never
 * moves, so it costs one small bitmap and nothing per frame.
 */
private val GrainBrush: ShaderBrush by lazy {
    val side = 96
    val random = Random(0xB11D)
    val pixels = IntArray(side * side) {
        val a = random.nextInt(0, 256)
        (a shl 24) or 0x00FFFFFF
    }
    val bitmap = android.graphics.Bitmap.createBitmap(pixels, side, side, android.graphics.Bitmap.Config.ARGB_8888)
    val image: ImageBitmap = bitmap.asImageBitmap()
    ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
}

/**
 * A surface that takes part in hit testing over its whole area without
 * consuming anything: its own buttons still work, and the model behind it is
 * left alone. Every pane, sheet and panel over the house takes this first in
 * its modifier chain (cycle 3, H-01) — a Column with only a background lets a
 * touch on its title fall through to the viewport.
 */
fun Modifier.solidToFinger(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        // In the hit path, silent in every pass: watched to its end, nothing consumed.
        do {
            val event = awaitPointerEvent()
        } while (event.changes.any { it.pressed })
    }
}
