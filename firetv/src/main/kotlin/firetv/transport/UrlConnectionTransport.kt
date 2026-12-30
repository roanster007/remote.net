package firetv.transport

import firetv.FireTvUnreachableException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509ExtendedTrustManager

/** [HttpTransport] built on the platform's own HTTP client, which exists on both the JVM and Android. */
public class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 2_000,
    private val readTimeoutMs: Int = 5_000,
) : HttpTransport {

    override fun post(request: HttpRequest): HttpResponse {
        // The TV is on the LAN, so a system proxy could not reach it.
        val connection = URI.create(request.url).toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
        try {
            val body = request.json.orEmpty().toByteArray()
            configure(connection, request, body.size)
            try {
                // Includes the TLS handshake. Nothing has been sent to the API until this returns.
                connection.connect()
            } catch (e: IOException) {
                throw FireTvUnreachableException("Could not connect to ${connection.url.authority}", e)
            }
            connection.outputStream.use { it.write(body) }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            return HttpResponse(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    private fun configure(connection: HttpURLConnection, request: HttpRequest, bodySize: Int) {
        if (connection is HttpsURLConnection) {
            connection.sslSocketFactory = acceptAnyCertificate
            connection.setHostnameVerifier { _, _ -> true }
        }
        connection.requestMethod = "POST"
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.instanceFollowRedirects = false
        connection.doOutput = true
        // Without fixed-length streaming, HttpURLConnection silently resends a POST when the server
        // drops the connection, which would press a key twice. Hence also for empty bodies.
        connection.setFixedLengthStreamingMode(bodySize)
        connection.setRequestProperty("Connection", "close")
        // Always set, or HttpURLConnection claims the body is a submitted form.
        connection.setRequestProperty(
            "Content-Type",
            if (request.json != null) "application/json; charset=utf-8" else "text/plain; charset=utf-8",
        )
        request.headers.forEach(connection::setRequestProperty)
    }

    private companion object {
        /**
         * The TV's certificate does not verify (see openapi.yaml), so this traffic is encrypted but the
         * TV is not authenticated. Set per connection, so the host app's other HTTPS is unaffected.
         */
        val acceptAnyCertificate: SSLSocketFactory by lazy {
            SSLContext.getInstance("TLS")
                .apply { init(null, arrayOf(AcceptAnyCertificate), SecureRandom()) }
                .socketFactory
        }
    }

    private object AcceptAnyCertificate : X509ExtendedTrustManager() {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) = Unit
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
