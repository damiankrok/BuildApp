@file:Suppress("UNUSED_PARAMETER")
package androidx.core.content
import android.content.Context
object ContextCompat {
    const val RECEIVER_NOT_EXPORTED = 4; const val RECEIVER_EXPORTED = 2
    fun checkSelfPermission(c: Context, p: String): Int = if (com.buildplan.ios.Phone.allows(p)) 0 else -1
    fun registerReceiver(c: Context, r: android.content.BroadcastReceiver, f: android.content.IntentFilter, flags: Int): android.content.Intent? = null
    fun getMainExecutor(c: Context) = Unit
}
open class FileProvider { companion object { fun getUriForFile(c: Context, who: String, f: java.io.File) = android.net.Uri(f) } }
