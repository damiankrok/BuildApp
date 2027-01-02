@file:Suppress("unused", "UNUSED_PARAMETER", "UNCHECKED_CAST")
package android.content

import android.net.Uri
import com.buildplan.ios.Phone
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.reflect.KClass
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/** The app's own corner of the phone: its folders, its files from the package, its choices. There is one. */
open class Context {
    val applicationContext: Context get() = this
    val packageName: String get() = NSBundle.mainBundle.bundleIdentifier ?: "pl.buildplan.app"
    val filesDir: File by lazy { folder(NSApplicationSupportDirectory, "files") }
    val cacheDir: File by lazy { folder(NSCachesDirectory, "cache") }
    val noBackupFilesDir: File by lazy { folder(NSCachesDirectory, "kept") }
    val assets = android.content.res.AssetManager()
    val contentResolver = ContentResolver()
    val resources = android.content.res.Resources()
    val packageManager = android.content.pm.PackageManager()
    val applicationInfo = android.content.pm.ApplicationInfo()
    private fun folder(place: ULong, name: String) = File(NSSearchPathForDirectoriesInDomains(place, NSUserDomainMask, true).first() as String, name).also { it.mkdirs() }
    private val choices = HashMap<String, SharedPreferences>()
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = java.lang.synchronized(choices) { choices.getOrPut(name) { SharedPreferences(File(File(filesDir.parentFile, "choices"), "$name.json")) } }
    fun getDir(name: String, mode: Int) = File(filesDir, name).also { it.mkdirs() }
    fun getString(id: Int, vararg args: Any): String = com.buildplan.ios.word(id, args)
    fun <T : Any> getSystemService(of: KClass<T>): T? = when (of) { ClipboardManager::class -> ClipboardManager(); android.location.LocationManager::class -> android.location.LocationManager(); android.os.PowerManager::class -> android.os.PowerManager(); android.view.accessibility.AccessibilityManager::class -> android.view.accessibility.AccessibilityManager(); else -> null } as T?
    fun getSystemService(name: String): Any? = null
    fun startActivity(i: Intent) = Phone.open(i)
    fun unregisterReceiver(r: BroadcastReceiver) {}
    fun sendBroadcast(i: Intent) {}
    companion object { const val MODE_PRIVATE = 0; const val ACTIVITY_SERVICE = "activity"; internal val one = android.app.Application() }
}
abstract class BroadcastReceiver { abstract fun onReceive(context: Context, intent: Intent) }
class IntentFilter(vararg actions: String) { fun addAction(a: String) {} }
class ActivityNotFoundException : RuntimeException()
class ComponentName(val context: Context, val name: Any)
interface ComponentCallbacks2 { fun onConfigurationChanged(config: android.content.res.Configuration); fun onLowMemory(); fun onTrimMemory(level: Int); companion object { const val TRIM_MEMORY_BACKGROUND = 40 } }

/** What is handed to the phone's own sheets: files and words to share, or a place in the settings. */
class Intent(var action: String? = null) {
    constructor(action: String?, data: Uri?) : this(action) { this.data = data }
    constructor(context: Context, of: Any) : this("")
    var component: ComponentName? = null; var type: String? = null; var data: Uri? = null; var clipData: ClipData? = null; var flags = 0
    internal val extras = HashMap<String, Any?>()
    fun setType(t: String): Intent { type = t; return this }
    fun setAction(a: String): Intent { action = a; return this }
    fun setData(u: Uri): Intent { data = u; return this }
    fun addFlags(f: Int): Intent { flags = flags or f; return this }
    fun putExtra(k: String, v: Any?): Intent { extras[k] = v; return this }
    fun putParcelableArrayListExtra(k: String, v: ArrayList<Uri>): Intent { extras[k] = v; return this }
    fun getStringExtra(k: String) = extras[k] as? String
    fun getIntExtra(k: String, or: Int) = extras[k] as? Int ?: or
    fun getBooleanExtra(k: String, or: Boolean) = extras[k] as? Boolean ?: or
    companion object {
        const val ACTION_SEND = "send"; const val ACTION_SEND_MULTIPLE = "sendAll"; const val ACTION_VIEW = "view"
        const val EXTRA_STREAM = "stream"; const val EXTRA_TEXT = "text"; const val EXTRA_SUBJECT = "subject"; const val EXTRA_TITLE = "title"; const val EXTRA_MIME_TYPES = "types"
        const val FLAG_GRANT_READ_URI_PERMISSION = 1; const val FLAG_ACTIVITY_NEW_TASK = 2; const val FLAG_ACTIVITY_CLEAR_TASK = 4
        fun createChooser(i: Intent, title: CharSequence?): Intent = i
        fun makeRestartActivityTask(c: ComponentName?) = Intent("restart")
    }
}

class ClipData(val description: ClipDescription, first: Item) {
    private val items = arrayListOf(first)
    class Item(val text: CharSequence?, val uri: Uri? = null) { constructor(uri: Uri) : this(null, uri); fun coerceToText(c: Context): CharSequence? = text }
    val itemCount get() = items.size
    fun getItemAt(i: Int) = items[i]
    fun addItem(i: Item) { items.add(i) }
    companion object {
        fun newPlainText(label: CharSequence?, t: CharSequence) = ClipData(ClipDescription(label, arrayOf("text/plain")), Item(t))
        fun newUri(r: ContentResolver, label: CharSequence?, u: Uri) = ClipData(ClipDescription(label, arrayOf("*/*")), Item(u))
        fun newRawUri(label: CharSequence?, u: Uri) = ClipData(ClipDescription(label, arrayOf("*/*")), Item(u))
    }
}
class ClipDescription(val label: CharSequence?, private val types: Array<String>) {
    fun hasMimeType(t: String) = types.any { it == t || t.endsWith("/*") && it.startsWith(t.dropLast(1)) }
    companion object { const val MIMETYPE_TEXT_PLAIN = "text/plain"; const val MIMETYPE_TEXT_HTML = "text/html" }
}
class ClipboardManager {
    fun interface OnPrimaryClipChangedListener { fun onPrimaryClipChanged() }
    fun addPrimaryClipChangedListener(l: OnPrimaryClipChangedListener) { heard[l] = platform.Foundation.NSNotificationCenter.defaultCenter.addObserverForName(platform.UIKit.UIPasteboardChangedNotification, null, platform.Foundation.NSOperationQueue.mainQueue) { l.onPrimaryClipChanged() } }
    fun removePrimaryClipChangedListener(l: OnPrimaryClipChangedListener) { heard.remove(l)?.let { platform.Foundation.NSNotificationCenter.defaultCenter.removeObserver(it) } }
    private companion object { val heard = HashMap<OnPrimaryClipChangedListener, platform.darwin.NSObjectProtocol>() }
    private val board get() = platform.UIKit.UIPasteboard.generalPasteboard
    fun hasPrimaryClip() = board.hasStrings || board.hasImages
    val primaryClipDescription: ClipDescription? get() = if (board.hasImages) ClipDescription(null, arrayOf("image/png")) else if (board.hasStrings) ClipDescription(null, arrayOf("text/plain")) else null
    var primaryClip: ClipData?
        get() = if (board.hasImages) Phone.copiedPicture()?.let { ClipData(ClipDescription(null, arrayOf("image/png")), ClipData.Item(it)) } else board.string?.let { ClipData.newPlainText(null, it) }
        set(v) { board.string = v?.getItemAt(0)?.text?.toString() ?: "" }
    fun setPrimaryClip(c: ClipData) { primaryClip = c }
}

class ContentResolver {
    fun openInputStream(u: Uri): InputStream? = FileInputStream(u.file)
    fun openOutputStream(u: Uri, mode: String = "w"): OutputStream? = Phone.writing(u)
    fun getType(u: Uri): String? = when (u.file.extension.lowercase()) { "pdf" -> "application/pdf"; "png" -> "image/png"; "zip" -> "application/zip"; "heic" -> "image/heic"; else -> "image/jpeg" }
    fun registerContentObserver(u: Uri, all: Boolean, o: android.database.ContentObserver) {}
    fun unregisterContentObserver(o: android.database.ContentObserver) {}
}

/** The app's choices, each with its kind beside it, in one file that is replaced whole. */
class SharedPreferences internal constructor(private val file: File) {
    private val kept = HashMap<String, Any>()
    init {
        if (file.isFile) runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, List<String>>>(file.readText()) }.getOrNull()?.forEach { (k, v) ->
            kept[k] = when (v[0]) { "b" -> v[1] == "1"; "i" -> v[1].toInt(); "l" -> v[1].toLong(); "f" -> v[1].toFloat(); "S" -> v.drop(1).toSet(); else -> v[1] }
        }
    }
    val all: Map<String, *> get() = java.lang.synchronized(this) { HashMap(kept) }
    private fun at(k: String) = java.lang.synchronized(this) { kept[k] }
    fun contains(k: String) = at(k) != null
    fun getString(k: String, or: String?): String? = at(k) as? String ?: or
    fun getInt(k: String, or: Int) = at(k) as? Int ?: or
    fun getLong(k: String, or: Long) = at(k) as? Long ?: or
    fun getFloat(k: String, or: Float) = at(k) as? Float ?: or
    fun getBoolean(k: String, or: Boolean) = at(k) as? Boolean ?: or
    fun getStringSet(k: String, or: Set<String>?): Set<String>? = at(k) as? Set<String> ?: or
    fun edit() = Editor()
    inner class Editor {
        private val next = LinkedHashMap<String, Any?>(); private var wipe = false
        fun putString(k: String, v: String?): Editor { next[k] = v; return this }
        fun putInt(k: String, v: Int): Editor { next[k] = v; return this }
        fun putLong(k: String, v: Long): Editor { next[k] = v; return this }
        fun putFloat(k: String, v: Float): Editor { next[k] = v; return this }
        fun putBoolean(k: String, v: Boolean): Editor { next[k] = v; return this }
        fun putStringSet(k: String, v: Set<String>?): Editor { next[k] = v?.toSet(); return this }
        fun remove(k: String): Editor { next[k] = null; return this }
        fun clear(): Editor { wipe = true; return this }
        fun apply() { commit() }
        fun commit(): Boolean = java.lang.synchronized(this@SharedPreferences) {
            if (wipe) kept.clear()
            next.forEach { (k, v) -> if (v == null) kept.remove(k) else kept[k] = v }
            val written = kept.mapValues { (_, v) -> when (v) { is Boolean -> listOf("b", if (v) "1" else "0"); is Int -> listOf("i", "$v"); is Long -> listOf("l", "$v"); is Float -> listOf("f", "$v"); is Set<*> -> listOf("S") + v.map { it.toString() }; else -> listOf("s", v.toString()) } }
            try {
                file.parentFile?.mkdirs(); val part = File(file.path + ".part")
                part.writeText(kotlinx.serialization.json.Json.encodeToString(written)); part.renameTo(file)
            } catch (e: IOException) { false }
        }
    }
}
