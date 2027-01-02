package com.buildplan.preview
/** The one language of the product's words, for their plural and number rules. */
val PRODUCT_LOCALE: java.util.Locale = java.util.Locale.forLanguageTag("pl-PL")
object BuildConfig {
    const val DEBUG = false; const val DEV_TOOLS = false; const val ANALYZER_API_BASE_URL = ""
    private fun said(k: String) = platform.Foundation.NSBundle.mainBundle.objectForInfoDictionaryKey(k) as? String
    val VERSION_CODE: Int get() = said("CFBundleVersion")?.toIntOrNull() ?: 0
    val VERSION_NAME: String get() = said("CFBundleShortVersionString") ?: ""
}
