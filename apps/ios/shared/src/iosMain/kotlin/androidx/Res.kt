package androidx.compose.ui.res
import androidx.compose.runtime.Composable
import com.buildplan.preview.Words
@Composable fun stringResource(id: Int): String = Words.string[id]
@Composable fun stringResource(id: Int, vararg args: Any): String = com.buildplan.ios.word(id, args)
@Composable fun stringArrayResource(id: Int): Array<String> = Words.array[id]
@Composable fun pluralStringResource(id: Int, count: Int): String = com.buildplan.ios.plural(id, count, emptyArray())
@Composable fun pluralStringResource(id: Int, count: Int, vararg args: Any): String = com.buildplan.ios.plural(id, count, args)
