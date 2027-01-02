package android.content.pm
class PackageManager { fun getLaunchIntentForPackage(n: String): android.content.Intent? = android.content.Intent("restart").also { it.component = android.content.ComponentName(android.content.Context.one, n) }; fun getPackageInfo(n: String, flags: Int) = PackageInfo(); companion object { const val PERMISSION_GRANTED = 0; const val PERMISSION_DENIED = -1; const val FEATURE_CAMERA_ANY = "camera" }; fun hasSystemFeature(n: String) = platform.UIKit.UIImagePickerController.isSourceTypeAvailable(platform.UIKit.UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera) }
class ApplicationInfo { val nativeLibraryDir: String? = null }
/** When this copy of the app was put on the phone: the time of its program. */
class PackageInfo { val lastUpdateTime: Long get() = platform.Foundation.NSBundle.mainBundle.executablePath?.let { java.io.File(it).lastModified() } ?: 0L }
