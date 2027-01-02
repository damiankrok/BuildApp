package android.net
/** A file the phone has given us or we give it, or a page of the web. */
class Uri(val file: java.io.File, val web: String? = null) {
    override fun toString() = web ?: "file://${file.path}"
    override fun equals(other: Any?) = other is Uri && other.toString() == toString()
    override fun hashCode() = toString().hashCode()
    val lastPathSegment get() = file.name
    companion object { fun fromFile(f: java.io.File) = Uri(f); fun parse(t: String) = if (t.startsWith("http")) Uri(java.io.File("/"), t) else Uri(java.io.File(t.removePrefix("file://"))) }
}
