package android.os
class ParcelFileDescriptor private constructor(internal val file: java.io.File) : AutoCloseable { override fun close() {}
    companion object { const val MODE_READ_ONLY = 1; fun open(f: java.io.File, mode: Int): ParcelFileDescriptor { if (!f.isFile) throw java.io.FileNotFoundException(f.path); return ParcelFileDescriptor(f) } } }
