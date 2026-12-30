package com.buildplan.preview.render

import android.graphics.Bitmap
import com.buildplan.preview.photos.PhotoPanel
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MathUtils
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.VertexBuffer
import com.google.android.filament.android.TextureHelper
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A straightened photo and the piece of wall [objectId] it lies on. The same object is the same upload. */
internal class LaidPhoto(val photoId: String, val objectId: String, val panel: PhotoPanel, val picture: Bitmap)

/**
 * The owner's photos on the walls they were taken of (OWNER, 1434). Each is one upload and one draw, behind whatever
 * stands before the wall; it is there while its wall is, and a tap on it opens the photo.
 */
internal class PhotoWalls(private val engine: Engine, private val scene: Scene, private val load: (String) -> Material) {
    private inner class Hung(val photo: LaidPhoto) {
        val entity = EntityManager.get().create()
        private val vertices: VertexBuffer
        private val indices: IndexBuffer
        private val texture: Texture
        val instance = material().createInstance()
        var shown = false
        private var sinceMs = 0L
        private var laid = -1f

        init {
            val p = photo.panel
            val count = p.vertices.size / 5
            val n = p.normal
            val out = floatArrayOf(n.x.toFloat(), n.y.toFloat(), n.z.toFloat())
            // To the right along the wall, and up.
            val frame = FloatArray(4).also { MathUtils.packTangentFrame(n.z.toFloat(), 0f, -n.x.toFloat(), 0f, 1f, 0f, out[0], out[1], out[2], it) }
            val data = ByteBuffer.allocateDirect(count * STRIDE).order(ByteOrder.nativeOrder())
            for (i in 0 until count) { for (k in 0..4) data.putFloat(p.vertices[i * 5 + k]); for (q in frame) data.putFloat(q) }
            data.flip()
            vertices = VertexBuffer.Builder().vertexCount(count).bufferCount(1)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, STRIDE)
                .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 12, STRIDE)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.FLOAT4, 20, STRIDE).build(engine)
            vertices.setBufferAt(engine, 0, data)
            indices = IndexBuffer.Builder().indexCount(p.indices.size).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine)
            indices.setBuffer(engine, ByteBuffer.allocateDirect(p.indices.size * 2).order(ByteOrder.nativeOrder()).also { it.asShortBuffer().put(p.indices) })
            val w = photo.picture.width; val h = photo.picture.height
            texture = Texture.Builder().width(w).height(h).levels(32 - Integer.numberOfLeadingZeros(maxOf(w, h)))
                .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.SRGB8_A8).usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE).build(engine)
            TextureHelper.setBitmap(engine, texture, 0, photo.picture)
            texture.generateMipmaps(engine)
            instance.setParameter("picture", texture, SAMPLER)
            val xs = List(count) { p.vertices[it * 5] }; val ys = List(count) { p.vertices[it * 5 + 1] }; val zs = List(count) { p.vertices[it * 5 + 2] }
            fun half(v: List<Float>) = (v.max() - v.min()) / 2 + 0.01f
            fun middle(v: List<Float>) = (v.max() + v.min()) / 2
            RenderableManager.Builder(1).boundingBox(Box(middle(xs), middle(ys), middle(zs), half(xs), half(ys), half(zs))).culling(true).castShadows(false).receiveShadows(true)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, p.indices.size).material(0, instance).build(engine, entity)
        }

        /** True while it is still coming up. */
        fun step(want: Boolean, nowMs: Long, still: Boolean): Boolean {
            if (want != shown) {
                shown = want
                if (want) { scene.addEntity(entity); sinceMs = nowMs; laid = -1f } else scene.removeEntity(entity)
                if (!want) return true
            }
            if (!shown || laid == 1f) return false
            val t = if (still) 1f else ((nowMs - sinceMs) / RISE_MS).coerceIn(0f, 1f)
            laid = 1 - (1 - t) * (1 - t) * (1 - t)
            instance.setParameter("laid", if (laid == 1f) 1.01f else laid)
            return true
        }

        fun destroy() {
            if (shown) scene.removeEntity(entity)
            engine.renderableManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyMaterialInstance(instance)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
            engine.destroyTexture(texture)
        }
    }

    private var material: Material? = null
    private fun material() = material ?: load("materials/photo.filamat").also { material = it }
    private val hung = LinkedHashMap<LaidPhoto, Hung>()
    private var now: List<LaidPhoto> = emptyList()

    /** [visible]: whether a wall stands in the picture. One new photo a frame is uploaded. True when a frame is needed. */
    fun update(photos: List<LaidPhoto>, nowMs: Long, still: Boolean, visible: (String) -> Boolean): Boolean {
        var changed = false
        if (photos !== now) {
            now = photos
            val keep = photos.toHashSet()
            hung.entries.removeAll { (p, h) -> (p !in keep).also { if (it) { h.destroy(); changed = true } } }
        }
        photos.firstOrNull { it !in hung }?.let { hung[it] = Hung(it); changed = true }
        for (h in hung.values) if (h.step(visible(h.photo.objectId), nowMs, still)) changed = true
        return changed
    }

    fun photoOf(entity: Int): LaidPhoto? = hung.values.firstOrNull { it.entity == entity }?.photo

    fun destroy() {
        for (h in hung.values) h.destroy()
        hung.clear()
        now = emptyList()
        material?.let { engine.destroyMaterial(it) }
        material = null
    }

    private companion object {
        const val STRIDE = 36
        const val RISE_MS = 420f
        val SAMPLER = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE).apply { anisotropy = 4f }
    }
}
