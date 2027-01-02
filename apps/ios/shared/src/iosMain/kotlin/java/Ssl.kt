package javax.net.ssl
open class SSLException(m: String?) : java.io.IOException(m)
class HttpsURLConnection internal constructor(url: String) : java.net.HttpURLConnection(url)
