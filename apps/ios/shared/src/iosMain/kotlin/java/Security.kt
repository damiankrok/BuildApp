@file:OptIn(ExperimentalForeignApi::class)
package java.security

import java.io.InputStream
import java.io.OutputStream
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.*

/** SHA-256, the one the app asks for, by the phone itself. */
class MessageDigest private constructor() {
    private val parts = java.io.ByteArrayOutputStream()
    private val c = nativeHeap.alloc<CC_SHA256_CTX>()
    @Suppress("unused") @OptIn(kotlin.experimental.ExperimentalNativeApi::class) private val cleaner = kotlin.native.ref.createCleaner(c) { nativeHeap.free(it.rawPtr) }
    init { CC_SHA256_Init(c.ptr) }
    fun update(b: ByteArray, off: Int = 0, n: Int = b.size - off) { if (n > 0) b.usePinned { CC_SHA256_Update(c.ptr, it.addressOf(off), n.convert()) } }
    fun update(b: Byte) = update(byteArrayOf(b))
    fun update(b: java.nio.ByteBuffer) { update(b.bytes, b.base + b.position(), b.remaining()); b.position(b.limit()) }
    fun digest(): ByteArray { val out = UByteArray(32); out.usePinned { CC_SHA256_Final(it.addressOf(0), c.ptr) }; CC_SHA256_Init(c.ptr); return out.asByteArray() }
    fun digest(b: ByteArray): ByteArray { update(b); return digest() }
    fun reset() { CC_SHA256_Init(c.ptr) }
    companion object { fun getInstance(name: String): MessageDigest { require(name == "SHA-256"); return MessageDigest() } }
}
class DigestInputStream(private val from: InputStream, private val digest: MessageDigest) : InputStream() {
    override fun read(b: ByteArray, off: Int, len: Int) = from.read(b, off, len).also { if (it > 0) digest.update(b, off, it) }
    override fun close() = from.close()
}
class DigestOutputStream(private val to: OutputStream, private val digest: MessageDigest) : OutputStream() {
    override fun write(b: ByteArray, off: Int, len: Int) { to.write(b, off, len); digest.update(b, off, len) }
    override fun flush() = to.flush()
    override fun close() = to.close()
}
class SecureRandom { fun nextBytes(b: ByteArray) { if (b.isNotEmpty()) b.usePinned { platform.posix.arc4random_buf(it.addressOf(0), b.size.convert()) } }; fun nextInt(n: Int) = platform.posix.arc4random_uniform(n.toUInt()).toInt() }
