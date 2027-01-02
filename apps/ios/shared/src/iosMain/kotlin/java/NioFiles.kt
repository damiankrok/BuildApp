@file:Suppress("unused")
package java.nio.file

import java.io.File
import java.io.IOException

typealias Path = File
enum class StandardCopyOption { REPLACE_EXISTING, ATOMIC_MOVE, COPY_ATTRIBUTES }
enum class StandardOpenOption { READ, WRITE, CREATE, TRUNCATE_EXISTING, APPEND }
class AtomicMoveNotSupportedException(message: String? = null) : IOException(message)
object Files {
    fun move(from: File, to: File, vararg how: StandardCopyOption): File { if (!from.renameTo(to)) throw IOException("$from did not move to $to"); return to }
    fun copy(from: File, to: File, vararg how: StandardCopyOption): File = from.copyTo(to, StandardCopyOption.REPLACE_EXISTING in how)
    fun deleteIfExists(f: File): Boolean = f.delete()
    fun exists(f: File) = f.exists()
}
