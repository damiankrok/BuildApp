@file:OptIn(ExperimentalForeignApi::class)
package java.net

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import com.buildplan.ios.toByteArray
import com.buildplan.ios.toData
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.*
import platform.darwin.*

class URISyntaxException(m: String) : Exception(m)
open class SocketException(m: String?) : IOException(m)
class ConnectException(m: String?) : SocketException(m)
class SocketTimeoutException(m: String?) : IOException(m)
class UnknownHostException(m: String?) : IOException(m)
class MalformedURLException(m: String?) : IOException(m)
class URI(text: String) {
    private val m = Regex("(?:([A-Za-z][A-Za-z0-9+.-]*):)?(?://([^/?#]*))?([^?#]*)(?:\\?([^#]*))?(?:#(.*))?").matchEntire(text)?.takeIf { _ -> text.none { it <= ' ' || it in "<>\"{}|\\^`" } } ?: throw URISyntaxException(text)
    private fun part(i: Int) = m.groups[i]?.value
    val scheme get() = part(1); val rawPath get() = part(3); val path get() = part(3); val rawQuery get() = part(4); val rawFragment get() = part(5); val isAbsolute get() = scheme != null
    private val authority get() = part(2)
    val rawUserInfo get() = authority?.substringBeforeLast('@', "")?.takeIf { it.isNotEmpty() }
    private val place get() = authority?.substringAfterLast('@')
    val port: Int get() = place?.substringAfterLast(':', "")?.toIntOrNull() ?: -1
    val host: String? get() = place?.let { if (port >= 0) it.substringBeforeLast(':') else it.removeSuffix(":") }?.takeIf { it.isNotEmpty() && Regex("[A-Za-z0-9.-]+|\\[.*]").matches(it) }
}
class URL(private val text: String) {
    val protocol = text.substringBefore(':', ""); val host get() = URI(text).host ?: ""
    init { if (protocol.isEmpty()) throw MalformedURLException(text) }
    fun openConnection(): HttpURLConnection = javax.net.ssl.HttpsURLConnection(text)
    override fun toString() = text
}
/** One question to a server and its answer, waited for on the thread that asks. Certificates are the phone's business. */
open class HttpURLConnection internal constructor(private val url: String) {
    var requestMethod = "GET"; var connectTimeout = 10_000; var readTimeout = 10_000; var instanceFollowRedirects = true; var useCaches = true; var doOutput = false
    private val said = LinkedHashMap<String, String>(); private var body: ByteArrayOutputStream? = null
    private var task: NSURLSessionDataTask? = null; private var answer: NSHTTPURLResponse? = null; private var data = ByteArray(0); private var asked = false
    fun setRequestProperty(k: String, v: String) { said[k] = v }
    fun setFixedLengthStreamingMode(n: Int) {}
    val outputStream: java.io.OutputStream get() = body ?: ByteArrayOutputStream().also { body = it }
    private fun ask(): NSHTTPURLResponse {
        answer?.let { return it }
        if (asked) throw IOException("no answer")
        asked = true
        val q = NSMutableURLRequest.requestWithURL(NSURL.URLWithString(url) ?: throw IOException("bad address")).apply {
            setHTTPMethod(requestMethod); setTimeoutInterval(readTimeout / 1000.0); if (!useCaches) setCachePolicy(NSURLRequestReloadIgnoringLocalCacheData)
            said.forEach { (k, v) -> setValue(v, k) }; body?.let { setHTTPBody(it.toByteArray().toData()) }
        }
        val stay = !instanceFollowRedirects
        val guard = object : NSObject(), NSURLSessionTaskDelegateProtocol {
            override fun URLSession(session: NSURLSession, task: NSURLSessionTask, willPerformHTTPRedirection: NSHTTPURLResponse, newRequest: NSURLRequest, completionHandler: (NSURLRequest?) -> Unit) = completionHandler(if (stay) null else newRequest)
        }
        val session = NSURLSession.sessionWithConfiguration(NSURLSessionConfiguration.ephemeralSessionConfiguration, guard, null)
        val done = dispatch_semaphore_create(0); var wrong: NSError? = null
        task = session.dataTaskWithRequest(q) { d, r, e -> data = d?.toByteArray() ?: ByteArray(0); answer = r as? NSHTTPURLResponse; wrong = e; dispatch_semaphore_signal(done) }.also { it.resume() }
        dispatch_semaphore_wait(done, DISPATCH_TIME_FOREVER); session.finishTasksAndInvalidate()
        wrong?.let { e -> throw when (e.code) {
            NSURLErrorTimedOut -> SocketTimeoutException(e.localizedDescription); NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed, NSURLErrorNotConnectedToInternet -> UnknownHostException(e.localizedDescription)
            NSURLErrorCannotConnectToHost, NSURLErrorNetworkConnectionLost -> ConnectException(e.localizedDescription)
            in NSURLErrorClientCertificateRequired..NSURLErrorSecureConnectionFailed -> javax.net.ssl.SSLException(e.localizedDescription); else -> IOException(e.localizedDescription) } }
        return answer ?: throw IOException("no answer")
    }
    val responseCode: Int get() = ask().statusCode.toInt()
    val headerFields: Map<String?, List<String>> get() = ask().allHeaderFields.entries.associate { it.key.toString() to listOf(it.value.toString()) }
    fun getHeaderField(k: String): String? = headerFields.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value?.firstOrNull()
    val contentLengthLong: Long get() { ask(); return data.size.toLong() }
    val inputStream: InputStream get() { if (responseCode >= 400) throw IOException("HTTP $responseCode"); return ByteArrayInputStream(data) }
    val errorStream: InputStream? get() { ask(); return ByteArrayInputStream(data) }
    fun disconnect() { task?.cancel() }
}
