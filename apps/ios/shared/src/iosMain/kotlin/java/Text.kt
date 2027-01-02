@file:Suppress("unused")
package java.text

import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCanonicalMapping
import platform.Foundation.precomposedStringWithCanonicalMapping
import platform.Foundation.rangeOfComposedCharacterSequenceAtIndex
import kotlinx.cinterop.useContents

@Suppress("CAST_NEVER_SUCCEEDS")
object Normalizer {
    enum class Form { NFD, NFC }
    fun normalize(t: CharSequence, form: Form): String = (t.toString() as NSString).let { if (form == Form.NFD) it.decomposedStringWithCanonicalMapping else it.precomposedStringWithCanonicalMapping }
}

/** Steps over whole letters, so that a flag or an accent is deleted in one go. */
@Suppress("CAST_NEVER_SUCCEEDS")
class BreakIterator private constructor() {
    private var text = ""
    fun setText(t: String) { text = t }
    private fun around(i: Int): IntRange = (text as NSString).rangeOfComposedCharacterSequenceAtIndex(i.toULong()).useContents { location.toInt() until (location + length).toInt() }
    fun following(at: Int): Int = if (at >= text.length) DONE else around(at).last + 1
    fun preceding(at: Int): Int = if (at <= 0) DONE else around(at - 1).first
    fun isBoundary(at: Int): Boolean = at <= 0 || at >= text.length || around(at).first == at
    companion object { const val DONE = -1; fun getCharacterInstance() = BreakIterator() }
}

class SimpleDateFormat(private val pattern: String, private val locale: java.util.Locale = java.util.Locale.getDefault()) {
    fun format(d: java.util.Date): String = java.time.Instant.ofEpochMilli(d.time).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern(pattern, locale))
}
