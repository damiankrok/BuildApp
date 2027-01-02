@file:Suppress("unused", "MemberVisibilityCanBePrivate")
package com.google.android.filament

import com.buildplan.ios.Done
import com.buildplan.ios.Picked
import com.buildplan.ios.Setting
import com.buildplan.ios.Thing
import com.buildplan.ios.gpu
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.ShortBuffer
import kotlin.math.sqrt
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned

// Filament as the Android renderer knows it, for the calls that renderer makes. Every class is a number the C++ side knows.

internal inline fun <R> FloatArray.seen(block: (COpaquePointer) -> R): R = (if (isEmpty()) FloatArray(1) else this).usePinned { block(it.addressOf(0)) }
internal inline fun <R> IntArray.seen(block: (COpaquePointer) -> R): R = (if (isEmpty()) IntArray(1) else this).usePinned { block(it.addressOf(0)) }
internal inline fun <R> LongArray.seen(block: (COpaquePointer) -> R): R = (if (isEmpty()) LongArray(1) else this).usePinned { block(it.addressOf(0)) }
internal inline fun <R> DoubleArray.seen(block: (COpaquePointer) -> R): R = usePinned { block(it.addressOf(0)) }

/** What is left of a buffer between its position and its limit, where it lies. */
internal inline fun Buffer.seen(block: (COpaquePointer, Int) -> Unit) {
    val (bytes, from, size) = when (this) {
        is ByteBuffer -> Triple(bytes, base + position(), remaining())
        is FloatBuffer -> Triple(bytes, start, size)
        is IntBuffer -> Triple(bytes, start, size)
        is ShortBuffer -> Triple(bytes, start, size)
        else -> error("buffer")
    }
    if (size > 0) bytes.usePinned { block(it.addressOf(from), size) }
}

object Filament { fun init() {} }

abstract class Native(internal val at: Long) { val nativeObject: Long get() = at }

class Engine private constructor(at: Long) : Native(at) {
    enum class Backend { DEFAULT, OPENGL, VULKAN, METAL }
    var isValid = true; private set
    val backend = Backend.METAL
    val renderableManager = RenderableManager(this)
    val transformManager = TransformManager(this)
    val lightManager = LightManager(this)
    val entityManager get() = EntityManager.get()
    fun createRenderer() = Renderer(gpu.make(at, Thing.RENDERER))
    fun createScene() = Scene(gpu.make(at, Thing.SCENE))
    fun createView() = View(gpu.make(at, Thing.VIEW))
    fun createCamera(entity: Int) = Camera(gpu.camera(at, entity), entity)
    fun createSwapChain(surface: Any, flags: Long = 0) = SwapChain(gpu.swapChain(at, surface, flags))
    fun createFence() = Fence(this)
    fun flush() = gpu.flush(at, false)
    fun flushAndWait() = gpu.flush(at, true)
    fun destroyRenderer(x: Renderer) = gpu.destroy(at, Thing.RENDERER, x.at)
    fun destroyScene(x: Scene) = gpu.destroy(at, Thing.SCENE, x.at)
    fun destroyView(x: View) = gpu.destroy(at, Thing.VIEW, x.at)
    fun destroySwapChain(x: SwapChain) = gpu.destroy(at, Thing.SWAP_CHAIN, x.at)
    fun destroyMaterial(x: Material) = gpu.destroy(at, Thing.MATERIAL, x.at)
    fun destroyMaterialInstance(x: MaterialInstance) = gpu.destroy(at, Thing.INSTANCE, x.at)
    fun destroyVertexBuffer(x: VertexBuffer) = gpu.destroy(at, Thing.VERTICES, x.at)
    fun destroyIndexBuffer(x: IndexBuffer) = gpu.destroy(at, Thing.INDICES, x.at)
    fun destroyTexture(x: Texture) = gpu.destroy(at, Thing.TEXTURE, x.at)
    fun destroySkybox(x: Skybox) = gpu.destroy(at, Thing.SKYBOX, x.at)
    fun destroyIndirectLight(x: IndirectLight) = gpu.destroy(at, Thing.AMBIENT, x.at)
    fun destroyColorGrading(x: ColorGrading) = gpu.destroy(at, Thing.GRADING, x.at)
    fun destroyCameraComponent(entity: Int) = gpu.destroy(at, Thing.CAMERA, entity.toLong())
    fun destroyEntity(entity: Int) = gpu.dropComponents(at, entity)
    fun destroy() { isValid = false; gpu.destroy(at, Thing.ENGINE, at) }
    companion object { fun create() = Engine(gpu.engine()) }
}

class EntityManager private constructor() {
    fun create() = gpu.entity()
    fun destroy(entity: Int) = gpu.destroyEntity(entity)
    companion object { private val one = EntityManager(); fun get() = one }
}

class SwapChain internal constructor(at: Long) : Native(at)
class Fence internal constructor(private val engine: Engine) {
    enum class Mode { FLUSH, DONT_FLUSH }
    enum class FenceStatus { CONDITION_SATISFIED }
    companion object { fun waitAndDestroy(f: Fence, mode: Mode): FenceStatus { f.engine.flushAndWait(); return FenceStatus.CONDITION_SATISFIED } }
}

class Renderer internal constructor(at: Long) : Native(at) {
    class ClearOptions { var clearColor = FloatArray(4); var clear = false; var discard = true }
    var clearOptions = ClearOptions(); set(v) { field = v; v.clearColor.seen { gpu.clear(at, it, v.clear, v.discard) } }
    fun beginFrame(chain: SwapChain, nanos: Long) = gpu.begin(at, chain.at, nanos)
    fun render(view: View) = gpu.render(at, view.at)
    fun endFrame() = gpu.end(at)
}

class Scene internal constructor(at: Long) : Native(at) {
    var skybox: Skybox? = null; set(v) { field = v; push() }
    var indirectLight: IndirectLight? = null; set(v) { field = v; push() }
    private fun push() = gpu.sky(at, skybox?.at ?: 0L, indirectLight?.at ?: 0L)
    private val inside = HashSet<Int>()
    fun addEntity(e: Int) { inside.add(e); gpu.sceneEntity(at, e, true) }
    fun addEntities(all: IntArray) = all.forEach { addEntity(it) }
    fun removeEntity(e: Int) { inside.remove(e); gpu.sceneEntity(at, e, false) }
    fun removeEntities(all: IntArray) = all.forEach { removeEntity(it) }
    fun hasEntity(e: Int) = e in inside
    val entityCount get() = inside.size
    val renderableCount get() = inside.size
}

class Viewport(val left: Int, val bottom: Int, val width: Int, val height: Int)
class Box(val center: FloatArray, val halfExtent: FloatArray) {
    constructor() : this(FloatArray(3), FloatArray(3))
    fun setCenter(x: Float, y: Float, z: Float) { center[0] = x; center[1] = y; center[2] = z }
    fun setHalfExtent(x: Float, y: Float, z: Float) { halfExtent[0] = x; halfExtent[1] = y; halfExtent[2] = z }
    constructor(cx: Float, cy: Float, cz: Float, hx: Float, hy: Float, hz: Float) : this(floatArrayOf(cx, cy, cz), floatArrayOf(hx, hy, hz))
    internal fun six() = center + halfExtent
}

class Camera internal constructor(at: Long, val entity: Int) : Native(at) {
    enum class Projection { PERSPECTIVE, ORTHO }
    enum class Fov { VERTICAL, HORIZONTAL }
    private var sx = 1.0; private var sy = 1.0; private var dx = 0.0; private var dy = 0.0
    fun setProjection(fov: Double, aspect: Double, near: Double, far: Double, side: Fov) = gpu.lens(at, fov, aspect, near, far, side == Fov.VERTICAL)
    fun setProjection(kind: Projection, left: Double, right: Double, bottom: Double, top: Double, near: Double, far: Double) = doubleArrayOf(left, right, bottom, top, near, far).seen { gpu.box(at, kind == Projection.ORTHO, it) }
    fun setScaling(x: Double, y: Double) { sx = x; sy = y; gpu.frame(at, sx, sy, dx, dy) }
    fun setShift(x: Double, y: Double) { dx = x; dy = y; gpu.frame(at, sx, sy, dx, dy) }
    fun lookAt(ex: Double, ey: Double, ez: Double, tx: Double, ty: Double, tz: Double, ux: Double, uy: Double, uz: Double) = doubleArrayOf(ex, ey, ez, tx, ty, tz, ux, uy, uz).seen { gpu.look(at, it) }
    fun setExposure(aperture: Float, shutter: Float, iso: Float) = gpu.exposure(at, aperture, shutter, iso)
}

class View internal constructor(at: Long) : Native(at) {
    enum class QualityLevel { LOW, MEDIUM, HIGH, ULTRA }
    enum class BlendMode { OPAQUE, TRANSLUCENT }
    enum class AntiAliasing { NONE, FXAA }
    enum class ShadowType { PCF, VSM, DPCF, PCSS, PCFd }
    class MultiSampleAntiAliasingOptions { var enabled = false; var sampleCount = 4; var customResolve = false }
    class SoftShadowOptions { var penumbraScale = 1f; var penumbraRatioScale = 1f }
    class RenderQuality { var hdrColorBuffer = QualityLevel.HIGH }
    class DynamicResolutionOptions { var enabled = false; var homogeneousScaling = false; var minScale = 0.5f; var maxScale = 1f; var sharpness = 0.9f; var quality = QualityLevel.LOW }
    class AmbientOcclusionOptions {
        var radius = 0.3f; var power = 1f; var bias = 0.0005f; var resolution = 0.5f; var intensity = 1f; var bilateralThreshold = 0.05f
        var quality = QualityLevel.LOW; var lowPassFilter = QualityLevel.MEDIUM; var upsampling = QualityLevel.LOW; var enabled = false; var bentNormals = false; var minHorizonAngleRad = 0f
    }
    class BloomOptions {
        enum class BlendMode { ADD, INTERPOLATE }
        var strength = 0.1f; var resolution = 384; var levels = 6; var blendMode = BlendMode.ADD; var threshold = true; var enabled = false; var highlight = 1000f
        var quality = QualityLevel.LOW; var lensFlare = false
    }
    class VignetteOptions { var midPoint = 0.5f; var roundness = 0.5f; var feather = 0.5f; var color = floatArrayOf(0f, 0f, 0f, 1f); var enabled = false }
    class FogOptions {
        var distance = 0f; var cutOffDistance = Float.POSITIVE_INFINITY; var maximumOpacity = 1f; var height = 0f; var heightFalloff = 1f; var color = floatArrayOf(1f, 1f, 1f); var density = 0.1f
        var inScatteringStart = 0f; var inScatteringSize = -1f; var fogColorFromIbl = false; var skyColor: Texture? = null; var enabled = false
    }
    class PickingQueryResult(val renderable: Int, val depth: Float, val fragCoords: FloatArray)

    private fun push(what: Int, vararg n: Float) = n.seen { gpu.setting(at, what, it, n.size) }
    private fun f(b: Boolean) = if (b) 1f else 0f
    private fun f(q: Enum<*>) = q.ordinal.toFloat()

    var scene: Scene? = null; set(v) { field = v; gpu.viewOf(at, v?.at ?: 0L, camera?.at ?: 0L) }
    var camera: Camera? = null; set(v) { field = v; gpu.viewOf(at, scene?.at ?: 0L, v?.at ?: 0L) }
    var viewport = Viewport(0, 0, 1, 1); set(v) { field = v; gpu.viewport(at, v.left, v.bottom, v.width, v.height) }
    var blendMode = BlendMode.OPAQUE; set(v) { field = v; push(Setting.OPAQUE, f(v == BlendMode.OPAQUE)) }
    var isPostProcessingEnabled = true; set(v) { field = v; push(Setting.POST, f(v)) }
    fun setAntiAliasing(v: AntiAliasing) = push(Setting.ANTI_ALIASING, f(v))
    fun setShadowingEnabled(v: Boolean) = push(Setting.SHADOWS, f(v))
    fun setShadowType(v: ShadowType) = push(Setting.SHADOW_TYPE, f(v))
    fun setVisibleLayers(select: Int, values: Int) = push(Setting.LAYERS, select.toFloat(), values.toFloat())
    var multiSampleAntiAliasingOptions = MultiSampleAntiAliasingOptions(); set(v) { field = v; push(Setting.SAMPLES, f(v.enabled), v.sampleCount.toFloat()) }
    var softShadowOptions = SoftShadowOptions(); set(v) { field = v; push(Setting.SOFT_SHADOWS, v.penumbraScale, v.penumbraRatioScale) }
    var renderQuality = RenderQuality(); set(v) { field = v; push(Setting.QUALITY, f(v.hdrColorBuffer)) }
    var dynamicResolutionOptions = DynamicResolutionOptions(); set(v) { field = v; push(Setting.RESOLUTION, f(v.enabled), f(v.homogeneousScaling), v.minScale, v.maxScale, v.sharpness, f(v.quality)) }
    var ambientOcclusionOptions = AmbientOcclusionOptions(); set(v) { field = v; push(Setting.OCCLUSION, f(v.enabled), v.radius, v.power, v.bias, v.resolution, v.intensity, v.bilateralThreshold, f(v.quality), f(v.lowPassFilter), f(v.upsampling), f(v.bentNormals), v.minHorizonAngleRad) }
    var bloomOptions = BloomOptions(); set(v) { field = v; push(Setting.BLOOM, f(v.enabled), v.strength, v.resolution.toFloat(), v.levels.toFloat(), f(v.blendMode), f(v.threshold), v.highlight, f(v.quality)) }
    var vignetteOptions = VignetteOptions(); set(v) { field = v; push(Setting.VIGNETTE, f(v.enabled), v.midPoint, v.roundness, v.feather, v.color[0], v.color[1], v.color[2], v.color[3]) }
    var fogOptions = FogOptions(); set(v) { field = v; push(Setting.FOG, f(v.enabled), v.distance, v.cutOffDistance, v.maximumOpacity, v.height, v.heightFalloff, v.color[0], v.color[1], v.color[2], v.density, v.inScatteringStart, v.inScatteringSize, f(v.fogColorFromIbl)) }
    var colorGrading: ColorGrading? = null; set(v) { field = v; gpu.grading(at, v?.at ?: 0L) }
    fun pick(x: Int, y: Int, handler: android.os.Handler?, heard: (PickingQueryResult) -> Unit) = gpu.pick(at, x, y, object : Picked {
        override fun heard(entity: Int, depth: Float, x: Float, y: Float, z: Float) = heard(PickingQueryResult(entity, depth, floatArrayOf(x, y, z)))
    })
}

class Skybox internal constructor(at: Long) : Native(at) {
    fun setColor(r: Float, g: Float, b: Float, a: Float) = floatArrayOf(r, g, b, a).seen { gpu.skyColour(at, it) }
    class Builder {
        private var texture = 0L; private var sun = false; private val colour = floatArrayOf(0f, 0f, 0f, 1f)
        fun environment(t: Texture): Builder { texture = t.at; return this }
        fun showSun(v: Boolean): Builder { sun = v; return this }
        fun color(r: Float, g: Float, b: Float, a: Float): Builder { colour[0] = r; colour[1] = g; colour[2] = b; colour[3] = a; return this }
        fun build(e: Engine) = Skybox(colour.seen { gpu.skybox(e.at, texture, sun, it) })
    }
}
class IndirectLight internal constructor(at: Long, strength: Float) : Native(at) {
    var intensity = strength; set(v) { field = v; gpu.ambientStrength(at, v) }
    class Builder {
        private var texture = 0L; private var bands = 0; private var sh: FloatArray? = null; private var strength = 30_000f; private var turn: FloatArray? = null
        fun reflections(t: Texture): Builder { texture = t.at; return this }
        fun irradiance(bands: Int, sh: FloatArray): Builder { this.bands = bands; this.sh = sh; return this }
        fun intensity(v: Float): Builder { strength = v; return this }
        fun rotation(m: FloatArray): Builder { turn = m; return this }
        fun build(e: Engine): IndirectLight {
            fun made(a: COpaquePointer?, b: COpaquePointer?) = gpu.ambient(e.at, texture, bands, a, strength, b)
            val s = sh; val t = turn
            return IndirectLight(when { s != null && t != null -> s.seen { a -> t.seen { b -> made(a, b) } }; s != null -> s.seen { made(it, null) }; t != null -> t.seen { made(null, it) }; else -> made(null, null) }, strength)
        }
    }
}

open class ToneMapper internal constructor(internal val curve: Int) {
    class Linear : ToneMapper(0)
    class ACESLegacy : ToneMapper(1)
    class ACES : ToneMapper(2)
    class Filmic : ToneMapper(3)
    class Agx(look: AgxLook = AgxLook.NONE) : ToneMapper(4 + look.ordinal) { enum class AgxLook { NONE, PUNCHY, GOLDEN } }
}
class ColorGrading internal constructor(at: Long) : Native(at) {
    enum class QualityLevel { LOW, MEDIUM, HIGH, ULTRA }
    class Builder {
        private var curve = 1; private var quality = 1; private val steps = ArrayList<Float>()
        private fun step(what: Int, vararg n: Float): Builder { steps.add(what.toFloat()); steps.add(n.size.toFloat()); n.forEach { steps.add(it) }; return this }
        fun quality(q: QualityLevel): Builder { quality = q.ordinal; return this }
        fun toneMapper(t: ToneMapper): Builder { curve = t.curve; return this }
        fun exposure(v: Float) = step(0, v)
        fun nightAdaptation(v: Float) = step(1, v)
        fun whiteBalance(t: Float, tint: Float) = step(2, t, tint)
        fun contrast(v: Float) = step(3, v)
        fun vibrance(v: Float) = step(4, v)
        fun saturation(v: Float) = step(5, v)
        fun shadowsMidtonesHighlights(s: FloatArray, m: FloatArray, h: FloatArray, ranges: FloatArray) = step(6, *s, *m, *h, *ranges)
        fun slopeOffsetPower(s: FloatArray, o: FloatArray, p: FloatArray) = step(7, *s, *o, *p)
        fun curves(s: FloatArray, m: FloatArray, h: FloatArray) = step(8, *s, *m, *h)
        fun luminanceScaling(v: Boolean) = step(9, if (v) 1f else 0f)
        fun gamutMapping(v: Boolean) = step(10, if (v) 1f else 0f)
        fun channelMixer(r: FloatArray, g: FloatArray, b: FloatArray) = step(11, *r, *g, *b)
        fun build(e: Engine) = steps.toFloatArray().let { s -> ColorGrading(s.seen { gpu.colours(e.at, curve, quality, it, s.size) }) }
    }
}

class Material internal constructor(at: Long) : Native(at) {
    enum class CompilerPriorityQueue { CRITICAL, HIGH, LOW }
    enum class CullingMode { NONE, FRONT, BACK, FRONT_AND_BACK }
    object UserVariantFilterBit { const val DIRECTIONAL_LIGHTING = 1; const val DYNAMIC_LIGHTING = 2; const val SHADOW_RECEIVER = 4; const val SKINNING = 8; const val FOG = 16; const val VSM = 32; const val SSR = 64; const val STE = 128; const val ALL = 255 }
    val defaultInstance by lazy { createInstance() }
    fun createInstance(name: String? = null) = MaterialInstance(gpu.instance(at, name), this)
    fun hasParameter(name: String) = gpu.hasParameter(at, name)
    fun setDefaultParameter(name: String, t: Texture, s: TextureSampler) = defaultInstance.setParameter(name, t, s)
    fun setDefaultParameter(name: String, x: Float) = defaultInstance.setParameter(name, x)
    fun setDefaultParameter(name: String, x: Float, y: Float) = defaultInstance.setParameter(name, x, y)
    fun setDefaultParameter(name: String, x: Float, y: Float, z: Float) = defaultInstance.setParameter(name, x, y, z)
    fun setDefaultParameter(name: String, x: Float, y: Float, z: Float, w: Float) = defaultInstance.setParameter(name, x, y, z, w)
    private var owner = 0L
    fun compile(queue: CompilerPriorityQueue, variants: Int, handler: Any?, done: (() -> Unit)?) = gpu.compile(owner, at, queue != CompilerPriorityQueue.LOW, variants, object : Done { override fun done() { done?.invoke() } })
    class Builder {
        private lateinit var data: Buffer
        fun payload(b: Buffer, size: Int): Builder { data = b; return this }
        fun build(e: Engine): Material { var made = 0L; data.seen { p, n -> made = gpu.material(e.at, p, n) }; check(made != 0L) { "the material was refused" }; return Material(made).also { it.owner = e.at } }
    }
}

class MaterialInstance internal constructor(at: Long, val material: Material) : Native(at) {
    enum class FloatElement { FLOAT, FLOAT2, FLOAT3, FLOAT4, MAT3, MAT4 }
    enum class IntElement { INT, INT2, INT3, INT4 }
    private val few = FloatArray(4)
    private fun send(name: String, n: Int) = few.seen { gpu.floats(at, name, it, n, 1) }
    fun setParameter(name: String, x: Float) { few[0] = x; send(name, 1) }
    fun setParameter(name: String, x: Float, y: Float) { few[0] = x; few[1] = y; send(name, 2) }
    fun setParameter(name: String, x: Float, y: Float, z: Float) { few[0] = x; few[1] = y; few[2] = z; send(name, 3) }
    fun setParameter(name: String, x: Float, y: Float, z: Float, w: Float) { few[0] = x; few[1] = y; few[2] = z; few[3] = w; send(name, 4) }
    fun setParameter(name: String, v: Int) = intArrayOf(v).seen { gpu.ints(at, name, it, 1) }
    fun setParameter(name: String, v: Boolean) = gpu.flag(at, name, v)
    fun setParameter(name: String, t: Texture, s: TextureSampler) = gpu.picture(at, name, t.at, s.packed)
    fun setParameter(name: String, kind: FloatElement, v: FloatArray, from: Int, count: Int) {
        val w = when (kind) { FloatElement.MAT3 -> 9; FloatElement.MAT4 -> 16; else -> kind.ordinal + 1 }
        (if (from == 0) v else v.copyOfRange(from * w, (from + count) * w)).seen { gpu.floats(at, name, it, w, count) }
    }
    fun setPolygonOffset(scale: Float, constant: Float) = gpu.state(at, 0, scale, constant)
    fun setDepthWrite(v: Boolean) = gpu.state(at, 1, if (v) 1f else 0f, 0f)
    fun setDepthCulling(v: Boolean) = gpu.state(at, 2, if (v) 1f else 0f, 0f)
    fun setCullingMode(v: Material.CullingMode) = gpu.state(at, 3, v.ordinal.toFloat(), v.ordinal.toFloat())
    fun setCullingMode(colour: Material.CullingMode, shadow: Material.CullingMode) = gpu.state(at, 3, colour.ordinal.toFloat(), shadow.ordinal.toFloat())
    fun setDoubleSided(v: Boolean) = gpu.state(at, 4, if (v) 1f else 0f, 0f)
    fun setColorWrite(v: Boolean) = gpu.state(at, 5, if (v) 1f else 0f, 0f)
    fun setMaskThreshold(v: Float) = gpu.state(at, 6, v, 0f)
}

class VertexBuffer internal constructor(at: Long, val vertexCount: Int) : Native(at) {
    enum class VertexAttribute { POSITION, TANGENTS, COLOR, UV0, UV1, BONE_INDICES, BONE_WEIGHTS, UNUSED, CUSTOM0, CUSTOM1, CUSTOM2, CUSTOM3, CUSTOM4, CUSTOM5, CUSTOM6, CUSTOM7 }
    enum class AttributeType { BYTE, BYTE2, BYTE3, BYTE4, UBYTE, UBYTE2, UBYTE3, UBYTE4, SHORT, SHORT2, SHORT3, SHORT4, USHORT, USHORT2, USHORT3, USHORT4, INT, UINT, FLOAT, FLOAT2, FLOAT3, FLOAT4, HALF, HALF2, HALF3, HALF4 }
    fun setBufferAt(e: Engine, slot: Int, data: Buffer, to: Int = 0, count: Int = 0) = data.seen { p, n -> gpu.fillVertices(e.at, at, slot, p, n, to) }
    class Builder {
        private var count = 0; private var slots = 1; private val attributes = LinkedHashMap<VertexAttribute, IntArray>()
        fun vertexCount(n: Int): Builder { count = n; return this }
        fun bufferCount(n: Int): Builder { slots = n; return this }
        fun attribute(a: VertexAttribute, slot: Int, type: AttributeType, offset: Int = 0, stride: Int = 0): Builder { attributes[a] = intArrayOf(a.ordinal, slot, type.ordinal, offset, stride, 0); return this }
        fun normalized(a: VertexAttribute, v: Boolean = true): Builder { attributes[a]?.set(5, if (v) 1 else 0); return this }
        fun build(e: Engine): VertexBuffer { val all = attributes.values.fold(IntArray(0)) { s, a -> s + a }; return VertexBuffer(all.seen { gpu.vertices(e.at, count, slots, it, all.size) }, count) }
    }
}
class IndexBuffer internal constructor(at: Long, val indexCount: Int) : Native(at) {
    fun setBuffer(e: Engine, data: Buffer, to: Int = 0, count: Int = 0) = data.seen { p, n -> gpu.fillIndices(e.at, at, p, n, to) }
    class Builder {
        enum class IndexType { USHORT, UINT }
        private var count = 0; private var wide = true
        fun indexCount(n: Int): Builder { count = n; return this }
        fun bufferType(t: IndexType): Builder { wide = t == IndexType.UINT; return this }
        fun build(e: Engine) = IndexBuffer(gpu.indices(e.at, count, wide), count)
    }
}

class TextureSampler(val min: MinFilter = MinFilter.LINEAR, val mag: MagFilter = MagFilter.LINEAR, val s: WrapMode = WrapMode.CLAMP_TO_EDGE, val t: WrapMode = s, val r: WrapMode = s) {
    constructor(min: MinFilter, mag: MagFilter, wrap: WrapMode) : this(min, mag, wrap, wrap, wrap)
    constructor(mag: MagFilter, wrap: WrapMode) : this(MinFilter.entries[mag.ordinal], mag, wrap, wrap, wrap)
    enum class MinFilter { NEAREST, LINEAR, NEAREST_MIPMAP_NEAREST, LINEAR_MIPMAP_NEAREST, NEAREST_MIPMAP_LINEAR, LINEAR_MIPMAP_LINEAR }
    enum class MagFilter { NEAREST, LINEAR }
    enum class WrapMode { CLAMP_TO_EDGE, REPEAT, MIRRORED_REPEAT }
    var anisotropy = 1f
    internal val packed: Int get() = min.ordinal or (mag.ordinal shl 4) or (s.ordinal shl 8) or (t.ordinal shl 12) or (r.ordinal shl 16) or (anisotropy.toInt().countTrailingZeroBits().coerceIn(0, 4) shl 20)
}
class Texture internal constructor(at: Long, private val w: Int, private val h: Int, val levels: Int) : Native(at) {
    enum class Sampler { SAMPLER_2D, SAMPLER_2D_ARRAY, SAMPLER_CUBEMAP, SAMPLER_EXTERNAL, SAMPLER_3D, SAMPLER_CUBEMAP_ARRAY }
    enum class Format { R, R_INTEGER, RG, RG_INTEGER, RGB, RGB_INTEGER, RGBA, RGBA_INTEGER, UNUSED, DEPTH_COMPONENT, DEPTH_STENCIL, STENCIL_INDEX, ALPHA }
    enum class Type { UBYTE, BYTE, USHORT, SHORT, UINT, INT, HALF, FLOAT, COMPRESSED }
    enum class InternalFormat { R8, RG8, RGBA8, SRGB8_A8, R16F, RG16F, RGBA16F, R11F_G11F_B10F, R32F, RGBA32F }
    object Usage { const val COLOR_ATTACHMENT = 1; const val DEPTH_ATTACHMENT = 2; const val STENCIL_ATTACHMENT = 4; const val UPLOADABLE = 8; const val SAMPLEABLE = 16; const val SUBPASS_INPUT = 32; const val BLIT_SRC = 64; const val BLIT_DST = 128; const val PROTECTED = 256; const val GEN_MIPMAPPABLE = 512; const val DEFAULT = UPLOADABLE or SAMPLEABLE }
    class PixelBufferDescriptor(val storage: Buffer, val format: Format, val type: Type, alignment: Int = 1)
    fun getWidth(level: Int) = maxOf(1, w shr level)
    fun getHeight(level: Int) = maxOf(1, h shr level)
    private fun fill(e: Engine, n: IntArray, d: PixelBufferDescriptor) = d.storage.seen { p, size -> n.seen { gpu.fillTexture(e.at, at, it, p, size) } }
    fun setImage(e: Engine, level: Int, d: PixelBufferDescriptor) = setImage(e, level, 0, 0, getWidth(level), getHeight(level), d)
    fun setImage(e: Engine, level: Int, x: Int, y: Int, width: Int, height: Int, d: PixelBufferDescriptor) = setImage(e, level, x, y, 0, width, height, 1, d)
    fun setImage(e: Engine, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, d: PixelBufferDescriptor) = fill(e, intArrayOf(level, x, y, z, width, height, depth, d.format.ordinal, d.type.ordinal), d)
    fun generateMipmaps(e: Engine) = gpu.mipmaps(e.at, at)
    class Builder {
        private var w = 1; private var h = 1; private var d = 1; private var levels = 1; private var sampler = Sampler.SAMPLER_2D; private var format = InternalFormat.RGBA8; private var usage = Usage.DEFAULT
        fun width(n: Int): Builder { w = n; return this }
        fun height(n: Int): Builder { h = n; return this }
        fun depth(n: Int): Builder { d = n; return this }
        fun levels(n: Int): Builder { levels = n; return this }
        fun sampler(s: Sampler): Builder { sampler = s; return this }
        fun format(f: InternalFormat): Builder { format = f; return this }
        fun usage(u: Int): Builder { usage = u; return this }
        // As many levels as the picture has, where more were asked for.
        fun build(e: Engine): Texture { val n = minOf(levels, 32 - maxOf(w, h).countLeadingZeroBits()); return Texture(intArrayOf(w, h, d, n, sampler.ordinal, format.ordinal, usage).seen { gpu.texture(e.at, it) }, w, h, n) }
    }
}

/** An entity stands for its own component here: the C++ side finds the component by it. */
class RenderableManager internal constructor(private val engine: Engine) {
    enum class PrimitiveType(val value: Int) { POINTS(0), LINES(1), LINE_STRIP(3), TRIANGLES(4), TRIANGLE_STRIP(5) }
    fun getInstance(entity: Int) = entity
    fun hasComponent(entity: Int) = entity != 0
    fun destroy(entity: Int) = gpu.dropComponents(engine.at, entity)
    fun setMaterialInstanceAt(i: Int, part: Int, m: MaterialInstance) = gpu.shapeMaterial(engine.at, i, part, m.at)
    fun setGeometryAt(i: Int, part: Int, kind: PrimitiveType, v: VertexBuffer, x: IndexBuffer, from: Int, count: Int) = gpu.shapeGeometry(engine.at, i, part, kind.value, v.at, x.at, from, count)
    fun setGeometryAt(i: Int, part: Int, kind: PrimitiveType, v: VertexBuffer, x: IndexBuffer) = setGeometryAt(i, part, kind, v, x, 0, x.indexCount)
    fun setAxisAlignedBoundingBox(i: Int, b: Box) = b.six().seen { gpu.shapeBox(engine.at, i, it) }
    fun setCastShadows(i: Int, v: Boolean) = gpu.shapeOption(engine.at, i, 0, if (v) 1 else 0)
    fun setReceiveShadows(i: Int, v: Boolean) = gpu.shapeOption(engine.at, i, 1, if (v) 1 else 0)
    fun setPriority(i: Int, v: Int) = gpu.shapeOption(engine.at, i, 2, v)
    fun setCulling(i: Int, v: Boolean) = gpu.shapeOption(engine.at, i, 3, if (v) 1 else 0)
    class Builder(private val count: Int) {
        // Five numbers a part: primitive, vertices, indices, first, how many; then its material and its blend order.
        private val parts = LongArray(count * 7); private val options = intArrayOf(0, 0, 4, 1, 1, 1, 1); private var box = Box(0f, 0f, 0f, 0f, 0f, 0f)
        fun geometry(i: Int, kind: PrimitiveType, v: VertexBuffer, x: IndexBuffer, from: Int, n: Int): Builder { longArrayOf(kind.value.toLong(), v.at, x.at, from.toLong(), n.toLong()).copyInto(parts, i * 7); return this }
        fun geometry(i: Int, kind: PrimitiveType, v: VertexBuffer, x: IndexBuffer) = geometry(i, kind, v, x, 0, x.indexCount)
        fun material(i: Int, m: MaterialInstance): Builder { parts[i * 7 + 5] = m.at; return this }
        fun blendOrder(i: Int, order: Int): Builder { parts[i * 7 + 6] = order.toLong(); return this }
        fun boundingBox(b: Box): Builder { box = b; return this }
        fun castShadows(v: Boolean): Builder { options[0] = if (v) 1 else 0; return this }
        fun receiveShadows(v: Boolean): Builder { options[1] = if (v) 1 else 0; return this }
        fun instances(n: Int): Builder { options[5] = n; return this }
        fun fog(v: Boolean): Builder { options[6] = if (v) 1 else 0; return this }
        fun priority(v: Int): Builder { options[2] = v; return this }
        fun culling(v: Boolean): Builder { options[3] = if (v) 1 else 0; return this }
        fun lightChannel(n: Int, v: Boolean): Builder { options[4] = if (v) options[4] or (1 shl n) else options[4] and (1 shl n).inv(); return this }
        fun build(e: Engine, entity: Int) { parts.seen { p -> options.seen { o -> box.six().seen { b -> gpu.shape(e.at, entity, p, count, o, b) } } } }
    }
}

class TransformManager internal constructor(private val engine: Engine) {
    fun hasComponent(entity: Int) = gpu.placed(engine.at, entity)
    fun getInstance(entity: Int) = entity
    fun create(entity: Int): Int { gpu.place(engine.at, entity, null, 0); return entity }
    fun create(entity: Int, parent: Int, m: FloatArray?): Int { if (m == null) gpu.place(engine.at, entity, null, parent) else m.seen { gpu.place(engine.at, entity, it, parent) }; return entity }
    fun destroy(entity: Int) {}
    fun setTransform(i: Int, m: FloatArray) = m.seen { gpu.move(engine.at, i, it) }
    fun setParent(i: Int, parent: Int) = gpu.placeUnder(engine.at, i, parent)
    fun openLocalTransformTransaction() = gpu.together(engine.at, true)
    fun commitLocalTransformTransaction() = gpu.together(engine.at, false)
}

class LightManager internal constructor(private val engine: Engine) {
    enum class Type { SUN, DIRECTIONAL, POINT, FOCUSED_SPOT, SPOT }
    class ShadowOptions {
        var mapSize = 1024; var shadowCascades = 1; var constantBias = 0.001f; var normalBias = 1f; var shadowFar = 0f; var shadowNearHint = 1f; var shadowFarHint = 100f
        var stable = false; var lispsm = true; var screenSpaceContactShadows = false; var stepCount = 8; var maxShadowDistance = 0.3f; var shadowBulbRadius = 0.02f; var polygonOffsetConstant = 0.5f; var polygonOffsetSlope = 2f
        var cascadeSplitPositions = floatArrayOf(0.125f, 0.25f, 0.5f)
    }
    fun getInstance(entity: Int) = entity
    fun hasComponent(entity: Int) = entity != 0
    fun destroy(entity: Int) = gpu.dropComponents(engine.at, entity)
    fun setDirection(i: Int, x: Float, y: Float, z: Float) = gpu.lightSet(engine.at, i, 0, x, y, z)
    fun setPosition(i: Int, x: Float, y: Float, z: Float) = gpu.lightSet(engine.at, i, 1, x, y, z)
    fun setColor(i: Int, r: Float, g: Float, b: Float) = gpu.lightSet(engine.at, i, 2, r, g, b)
    fun setIntensity(i: Int, v: Float) = gpu.lightSet(engine.at, i, 3, v, 0f, 0f)
    fun setIntensityCandela(i: Int, v: Float) = gpu.lightSet(engine.at, i, 4, v, 0f, 0f)
    fun setFalloff(i: Int, v: Float) = gpu.lightSet(engine.at, i, 5, v, 0f, 0f)
    fun setSpotLightCone(i: Int, inner: Float, outer: Float) = gpu.lightSet(engine.at, i, 6, inner, outer, 0f)
    fun setShadowCaster(i: Int, v: Boolean) = gpu.lightSet(engine.at, i, 7, if (v) 1f else 0f, 0f, 0f)
    private val halo = HashMap<Int, FloatArray>()
    fun getSunHaloSize(i: Int) = halo[i]?.get(0) ?: 10f
    fun getSunHaloFalloff(i: Int) = halo[i]?.get(1) ?: 80f
    fun setSunHaloSize(i: Int, v: Float) { halo.getOrPut(i) { floatArrayOf(10f, 80f) }[0] = v; gpu.lightSet(engine.at, i, 9, v, 0f, 0f) }
    fun setSunHaloFalloff(i: Int, v: Float) { halo.getOrPut(i) { floatArrayOf(10f, 80f) }[1] = v; gpu.lightSet(engine.at, i, 10, v, 0f, 0f) }
    fun setSunAngularRadius(i: Int, v: Float) = gpu.lightSet(engine.at, i, 8, v, 0f, 0f)
    class Builder(private val type: Type) {
        // casts, channels, sun's radius, then: position, direction, colour, intensity, is it candela, falloff, cone, then the shadow.
        private var casts = 0f; private var channels = 1; private var sun = 0.545f; private val p = FloatArray(3); private val d = floatArrayOf(0f, -1f, 0f); private val c = floatArrayOf(1f, 1f, 1f)
        private var power = 100_000f; private var candela = 0f; private var falloff = 1f; private val cone = floatArrayOf(0.1f, 0.2f); private var shadow = ShadowOptions()
        fun castShadows(v: Boolean): Builder { casts = if (v) 1f else 0f; return this }
        fun lightChannel(n: Int, v: Boolean): Builder { channels = if (v) channels or (1 shl n) else channels and (1 shl n).inv(); return this }
        fun sunAngularRadius(v: Float): Builder { sun = v; return this }
        fun position(x: Float, y: Float, z: Float): Builder { p[0] = x; p[1] = y; p[2] = z; return this }
        fun direction(x: Float, y: Float, z: Float): Builder { d[0] = x; d[1] = y; d[2] = z; return this }
        fun color(r: Float, g: Float, b: Float): Builder { c[0] = r; c[1] = g; c[2] = b; return this }
        fun intensity(v: Float): Builder { power = v; candela = 0f; return this }
        fun intensityCandela(v: Float): Builder { power = v; candela = 1f; return this }
        fun falloff(v: Float): Builder { falloff = v; return this }
        fun spotLightCone(inner: Float, outer: Float): Builder { cone[0] = inner; cone[1] = outer; return this }
        fun shadowOptions(s: ShadowOptions): Builder { shadow = s; return this }
        fun build(e: Engine, entity: Int) {
            val s = shadow
            val n = floatArrayOf(casts, channels.toFloat(), sun, *p, *d, *c, power, candela, falloff, *cone, s.mapSize.toFloat(), s.shadowCascades.toFloat(), s.constantBias, s.normalBias, s.shadowFar, s.shadowNearHint, s.shadowFarHint, if (s.stable) 1f else 0f, if (s.lispsm) 1f else 0f,
                if (s.screenSpaceContactShadows) 1f else 0f, s.stepCount.toFloat(), s.maxShadowDistance, s.shadowBulbRadius, *s.cascadeSplitPositions, s.polygonOffsetConstant, s.polygonOffsetSlope)
            n.seen { gpu.light(e.at, entity, type.ordinal, it, n.size) }
        }
    }
}

object MathUtils {
    /** Tangent, bitangent and normal as one quaternion, whose sign says which hand the frame is of. */
    fun packTangentFrame(tx: Float, ty: Float, tz: Float, bx: Float, by: Float, bz: Float, nx: Float, ny: Float, nz: Float, q: FloatArray, at: Int = 0) {
        // The frame with the bitangent made of the other two, so that it is a turn and nothing else.
        val cx = ny * tz - nz * ty; val cy = nz * tx - nx * tz; val cz = nx * ty - ny * tx
        val t = tx + cy + nz
        var x: Float; var y: Float; var z: Float; var w: Float
        if (t > 0f) { val s = sqrt(t + 1f); w = s / 2; val k = 0.5f / s; x = (cz - ny) * k; y = (nx - tz) * k; z = (ty - cx) * k }
        else if (tx >= cy && tx >= nz) { val s = sqrt(tx - cy - nz + 1f); x = s / 2; val k = 0.5f / s; y = (cx + ty) * k; z = (nx + tz) * k; w = (cz - ny) * k }
        else if (cy >= nz) { val s = sqrt(cy - nz - tx + 1f); y = s / 2; val k = 0.5f / s; z = (ny + cz) * k; x = (cx + ty) * k; w = (nx - tz) * k }
        else { val s = sqrt(nz - tx - cy + 1f); z = s / 2; val k = 0.5f / s; x = (nx + tz) * k; y = (ny + cz) * k; w = (ty - cx) * k }
        val l = sqrt(x * x + y * y + z * z + w * w); x /= l; y /= l; z /= l; w /= l
        if (w < 0f) { x = -x; y = -y; z = -z; w = -w }
        // A 16-bit quaternion cannot keep the sign of a zero: w stands a hair off it.
        val least = 1f / 32767f
        if (w < least) { val k = sqrt(1f - least * least); x *= k; y *= k; z *= k; w = least }
        if ((cx * bx + cy * by + cz * bz) < 0f) { x = -x; y = -y; z = -z; w = -w }
        q[at] = x; q[at + 1] = y; q[at + 2] = z; q[at + 3] = w
    }
}
