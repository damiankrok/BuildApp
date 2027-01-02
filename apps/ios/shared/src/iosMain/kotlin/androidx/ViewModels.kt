package androidx.lifecycle
/** The app has one screen that lives as long as it does, and so do its models. */
abstract class AndroidViewModel(private val app: android.app.Application) : ViewModel() { @Suppress("UNCHECKED_CAST") fun <T : android.content.Context> getApplication(): T = app as T }
