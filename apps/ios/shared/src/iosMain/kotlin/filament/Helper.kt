package com.google.android.filament.android

import android.graphics.Bitmap
import com.google.android.filament.Engine
import com.google.android.filament.Texture

object TextureHelper {
    fun setBitmap(e: Engine, t: Texture, level: Int, b: Bitmap) = t.setImage(e, level, Texture.PixelBufferDescriptor(java.nio.ByteBuffer.wrap(b.rgba()), Texture.Format.RGBA, Texture.Type.UBYTE))
}
