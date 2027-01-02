package android.media

import kotlinx.cinterop.toKStringFromUtf8
import platform.Foundation.NSDictionary
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.Foundation.CFBridgingRelease
import platform.CoreFoundation.CFURLRef
import platform.Foundation.CFBridgingRetain

/** What a photograph says of itself: which way up, and when. */
@Suppress("UNCHECKED_CAST")
class ExifInterface private constructor(source: platform.ImageIO.CGImageSourceRef?) {
    constructor(path: String) : this(CGImageSourceCreateWithURL(CFBridgingRetain(NSURL.fileURLWithPath(path)) as CFURLRef, null))
    constructor(from: java.io.InputStream) : this(com.buildplan.ios.imageSource(from.readBytes()))
    private val all = source?.let { CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(it, 0u, null)) as? Map<Any?, *> }
    private val exif = all?.get("{Exif}") as? Map<Any?, *>
    private val tiff = all?.get("{TIFF}") as? Map<Any?, *>
    fun getAttributeInt(tag: String, or: Int): Int = if (tag == TAG_ORIENTATION) (all?.get("Orientation") as? Number)?.toInt() ?: or else or
    fun getAttribute(tag: String): String? = (if (tag == TAG_DATETIME) tiff?.get("DateTime") else exif?.get(tag)) as? String
    companion object { const val TAG_ORIENTATION = "Orientation"; const val TAG_DATETIME_ORIGINAL = "DateTimeOriginal"; const val TAG_DATETIME = "DateTime"; const val ORIENTATION_NORMAL = 1; const val ORIENTATION_ROTATE_90 = 6; const val ORIENTATION_ROTATE_180 = 3; const val ORIENTATION_ROTATE_270 = 8; const val ORIENTATION_UNDEFINED = 0 }
}
