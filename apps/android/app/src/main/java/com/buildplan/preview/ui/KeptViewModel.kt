package com.buildplan.preview.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buildplan.preview.BuildConfig
import com.buildplan.preview.kept.KeptChoices
import com.buildplan.preview.kept.KeptData
import com.buildplan.preview.kept.KeptRead
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface KeptStep {
    data object Writing : KeptStep
    data class Written(val bytes: Long) : KeptStep
    data object NotWritten : KeptStep
    data object Reading : KeptStep
    /** A whole copy waits; the owner says whether it takes the place of what is here. */
    data class Asking(val madeAt: Long) : KeptStep
    data class NotRead(val why: KeptRead) : KeptStep
}

/** The owner's data out to a file of theirs, and back in. */
class KeptViewModel(application: Application) : AndroidViewModel(application) {
    private val kept = KeptData(application.filesDir)

    internal var step by mutableStateOf<KeptStep?>(null)
        private set

    fun write(to: Uri) = work(KeptStep.Writing) {
        val app = getApplication<Application>()
        try {
            // "wt": a file chosen again is written anew, not over its beginning.
            val out = app.contentResolver.openOutputStream(to, "wt") ?: throw IOException("the file cannot be written")
            val manifest = out.use { kept.write(it, KeptChoices.read(app), BuildConfig.VERSION_NAME, System.currentTimeMillis()) }
            KeptStep.Written(manifest.files.sumOf { it.bytes })
        } catch (e: IOException) {
            KeptStep.NotWritten
        } catch (e: SecurityException) {
            KeptStep.NotWritten
        }
    }

    fun read(from: Uri) = work(KeptStep.Reading) {
        val app = getApplication<Application>()
        val read = try {
            app.contentResolver.openInputStream(from)?.use(kept::read) ?: KeptRead.Failed("the file cannot be read")
        } catch (e: IOException) {
            KeptRead.Failed(e.message.orEmpty())
        } catch (e: SecurityException) {
            KeptRead.Failed(e.message.orEmpty())
        }
        if (read is KeptRead.Ready) KeptStep.Asking(read.manifest.madeAt) else KeptStep.NotRead(read)
    }

    private fun work(during: KeptStep, what: () -> KeptStep?) {
        if (step == KeptStep.Writing || step == KeptStep.Reading) return
        step = during
        viewModelScope.launch { step = withContext(Dispatchers.IO) { what() } }
    }

    fun close() {
        if (step is KeptStep.Asking) work(KeptStep.Reading) { kept.forget(); null } else step = null
    }

    /** A new start puts the copy in place before anything reads the old data; nothing of this one may write after it. */
    fun startAnew() {
        val app = getApplication<Application>()
        val main = app.packageManager.getLaunchIntentForPackage(app.packageName)?.component ?: return
        if (!kept.confirm()) { step = KeptStep.NotRead(KeptRead.Failed("the copy is gone")); return }
        app.startActivity(Intent.makeRestartActivityTask(main))
        Runtime.getRuntime().exit(0)
    }
}
