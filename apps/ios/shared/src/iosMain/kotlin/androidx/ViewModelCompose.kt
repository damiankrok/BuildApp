package androidx.lifecycle.viewmodel.compose
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
@Composable inline fun <reified T : ViewModel> viewModel(): T = com.buildplan.ios.Models.of(T::class) as T
