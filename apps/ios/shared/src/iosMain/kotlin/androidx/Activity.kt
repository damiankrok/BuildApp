package androidx.activity.compose
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts.Ask
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
@Composable fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) = androidx.compose.ui.backhandler.BackHandler(enabled, onBack)
class Launcher<I, O>(private val ask: Ask<I, O>, private val heard: (O) -> Unit) { fun launch(input: I) = ask.ask(input, heard) }
@Composable fun <I, O> rememberLauncherForActivityResult(ask: Ask<I, O>, heard: (O) -> Unit): Launcher<I, O> { val now = rememberUpdatedState(heard); return remember { Launcher(ask) { now.value(it) } } }
