@file:OptIn(ExperimentalObjCName::class)
package com.buildplan.ios

import kotlin.experimental.ExperimentalObjCName
import kotlin.native.ObjCName
import kotlinx.cinterop.COpaquePointer

/**
 * What the iPhone app asks of Filament, in numbers and pointers alone: `app/Sources/FilamentGpu.mm` answers it in C++.
 * The classes the renderer knows from Android (`filament/Filament.kt`) stand on this. Memory is read before a call returns.
 */
@ObjCName("SharedGpu", exact = true)
interface Gpu {
    fun engine(): Long
    fun flush(engine: Long, wait: Boolean)
    /** [kind] is one of [Thing]. */
    fun destroy(engine: Long, kind: Int, thing: Long)
    fun make(engine: Long, kind: Int): Long

    fun entity(): Int
    fun destroyEntity(entity: Int)

    fun camera(engine: Long, entity: Int): Long
    fun lens(camera: Long, fov: Double, aspect: Double, near: Double, far: Double, vertical: Boolean)
    fun box(camera: Long, ortho: Boolean, sides: COpaquePointer)
    fun look(camera: Long, nine: COpaquePointer)
    fun frame(camera: Long, scaleX: Double, scaleY: Double, shiftX: Double, shiftY: Double)
    fun exposure(camera: Long, aperture: Float, shutter: Float, iso: Float)

    fun swapChain(engine: Long, layer: Any, flags: Long): Long
    fun begin(renderer: Long, chain: Long, nanos: Long): Boolean
    fun render(renderer: Long, view: Long)
    fun end(renderer: Long)
    fun clear(renderer: Long, rgba: COpaquePointer, clear: Boolean, discard: Boolean)

    fun viewOf(view: Long, scene: Long, camera: Long)
    fun viewport(view: Long, x: Int, y: Int, width: Int, height: Int)
    /** [what] is one of [Setting]; the numbers stand in the order of the class that sets them. */
    fun setting(view: Long, what: Int, numbers: COpaquePointer, count: Int)
    fun grading(view: Long, grading: Long)
    fun pick(view: Long, x: Int, y: Int, heard: Picked)

    fun sceneEntity(scene: Long, entity: Int, present: Boolean)
    fun sky(scene: Long, skybox: Long, light: Long)
    fun skybox(engine: Long, texture: Long, sun: Boolean, colour: COpaquePointer): Long
    fun skyColour(skybox: Long, colour: COpaquePointer)
    fun ambient(engine: Long, reflections: Long, bands: Int, harmonics: COpaquePointer?, intensity: Float, rotation: COpaquePointer?): Long
    fun ambientStrength(light: Long, intensity: Float)
    fun colours(engine: Long, curve: Int, quality: Int, steps: COpaquePointer, count: Int): Long

    fun material(engine: Long, data: COpaquePointer, size: Int): Long
    fun compile(engine: Long, material: Long, high: Boolean, variants: Int, heard: Done)
    fun instance(material: Long, name: String?): Long
    fun hasParameter(material: Long, name: String): Boolean
    /** [width] floats to an element, [count] elements. */
    fun floats(instance: Long, name: String, numbers: COpaquePointer, width: Int, count: Int)
    fun ints(instance: Long, name: String, numbers: COpaquePointer, width: Int)
    fun flag(instance: Long, name: String, value: Boolean)
    fun picture(instance: Long, name: String, texture: Long, sampler: Int)
    fun state(instance: Long, what: Int, a: Float, b: Float)

    fun vertices(engine: Long, count: Int, slots: Int, attributes: COpaquePointer, numbers: Int): Long
    fun fillVertices(engine: Long, buffer: Long, slot: Int, data: COpaquePointer, size: Int, at: Int)
    fun indices(engine: Long, count: Int, wide: Boolean): Long
    fun fillIndices(engine: Long, buffer: Long, data: COpaquePointer, size: Int, at: Int)
    /** Width, height, depth, levels, sampler, format, usage. */
    fun texture(engine: Long, seven: COpaquePointer): Long
    /** Level, x, y, z, width, height, depth, format, type. */
    fun fillTexture(engine: Long, texture: Long, nine: COpaquePointer, data: COpaquePointer, size: Int)
    fun mipmaps(engine: Long, texture: Long)

    /** [options]: casts, receives, priority, culls, light channels, copies, fog. */
    fun shape(engine: Long, entity: Int, parts: COpaquePointer, count: Int, options: COpaquePointer, box: COpaquePointer)
    fun shapeMaterial(engine: Long, entity: Int, part: Int, instance: Long)
    fun shapeGeometry(engine: Long, entity: Int, part: Int, kind: Int, vertices: Long, indices: Long, from: Int, count: Int)
    fun shapeBox(engine: Long, entity: Int, box: COpaquePointer)
    fun shapeOption(engine: Long, entity: Int, what: Int, value: Int)
    fun dropComponents(engine: Long, entity: Int)

    fun light(engine: Long, entity: Int, kind: Int, numbers: COpaquePointer, count: Int)
    /** [what]: 0 direction, 1 position, 2 colour, 3 intensity, 4 candela, 5 falloff, 6 cone, 7 casts shadows, 8 sun's radius, 9 halo's size, 10 its falloff. */
    fun lightSet(engine: Long, entity: Int, what: Int, a: Float, b: Float, c: Float)

    fun place(engine: Long, entity: Int, matrix: COpaquePointer?, parent: Int)
    fun move(engine: Long, entity: Int, matrix: COpaquePointer)
    fun placeUnder(engine: Long, entity: Int, parent: Int)
    fun placed(engine: Long, entity: Int): Boolean
    fun together(engine: Long, open: Boolean)
}

@ObjCName("SharedPicked", exact = true)
interface Picked { fun heard(entity: Int, depth: Float, x: Float, y: Float, z: Float) }
@ObjCName("SharedDone", exact = true)
interface Done { fun done() }

object Thing { const val ENGINE = 0; const val RENDERER = 1; const val SCENE = 2; const val VIEW = 3; const val SWAP_CHAIN = 4; const val MATERIAL = 5; const val INSTANCE = 6; const val VERTICES = 7; const val INDICES = 8; const val TEXTURE = 9; const val SKYBOX = 10; const val AMBIENT = 11; const val GRADING = 12; const val CAMERA = 13 }
object Setting { const val POST = 0; const val ANTI_ALIASING = 1; const val SAMPLES = 2; const val SHADOWS = 3; const val SHADOW_TYPE = 4; const val SOFT_SHADOWS = 5; const val RESOLUTION = 6; const val QUALITY = 7; const val OCCLUSION = 8; const val BLOOM = 9; const val VIGNETTE = 10; const val FOG = 11; const val OPAQUE = 12; const val DITHERING = 13; const val LAYERS = 14 }

/** The one the app was started with. */
internal lateinit var gpu: Gpu
