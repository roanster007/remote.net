package firetv.transport

import firetv.FireTvUnreachableException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509ExtendedTrustManager

/**
 * [HttpTransport] built on the platform's own HTTP client, which exists on both the JVM and Android.
 *
 * HTTPS requests with [HttpRequest.keepAlive] share a connection if they follow each other within
 * [MAX_IDLE_MS]. Use one instance for all requests to the TV, or there is nothing to share.
 */
public class UrlConnectionTransport internal constructor(
    private val connectTimeoutMs: Int,
    private val readTimeoutMs: Int,
    private val now: () -> Long,
) : HttpTransport {
    // Wall-clock time, because System.nanoTime() stands still while an Android phone sleeps.
    @JvmOverloads
    public constructor(connectTimeoutMs: Int = 2_000, readTimeoutMs: Int = 3_000) :
        this(connectTimeoutMs, readTimeoutMs, System::currentTimeMillis)

    /** The platform only shares connections made with the same factory, so a new one forces a new connection. */
    private var sharedFactory: SSLSocketFactory? = null
    private var lastUsed = 0L

    override fun post(request: HttpRequest): HttpResponse {
        // The TV is on the LAN, so a system proxy could not reach it.
        val connection = URI.create(request.url).toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
        // Only HTTPS connections can be told apart by their factory.
        val share = request.keepAlive && connection is HttpsURLConnection
        var reusable = false
        try {
            val body = request.json.orEmpty().toByteArray()
            configure(connection, request, body.size, share)
            try {
                // Includes the TLS handshake. Nothing has been sent to the API until this returns.
                connection.connect()
            } catch (e: IOException) {
                throw FireTvUnreachableException("Could not connect to ${connection.url.authority}", e)
            }
            connection.outputStream.use { it.write(body) }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            // Reading to the end is what lets the platform reuse the connection, whatever the status.
            val response = HttpResponse(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
            reusable = share
            return response
        } finally {
            if (!reusable) connection.disconnect()
            if (share) finishSharing(reusable)
        }
    }

    /** Returns the factory of the open connection, or a new one if that has been idle for too long. */
    @Synchronized
    private fun factoryToShare(): SSLSocketFactory {
        // A negative time means that the clock was changed, so the real idle time is unknown.
        val stillOpen = now() - lastUsed in 0 until MAX_IDLE_MS
        return sharedFactory?.takeIf { stillOpen } ?: newFactory().also { sharedFactory = it }
    }

    @Synchronized
    private fun finishSharing(reusable: Boolean) {
        lastUsed = now()
        if (!reusable) sharedFactory = null
    }

    private fun configure(connection: HttpURLConnection, request: HttpRequest, bodySize: Int, share: Boolean) {
        if (connection is HttpsURLConnection) {
            connection.sslSocketFactory = if (share) factoryToShare() else newFactory()
            connection.hostnameVerifier = acceptAnyHost
        }
        connection.requestMethod = "POST"
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.instanceFollowRedirects = false
        connection.doOutput = true
        // Without fixed-length streaming, HttpURLConnection silently resends a POST when the server
        // drops the connection, which would press a key twice. Hence also for empty bodies.
        connection.setFixedLengthStreamingMode(bodySize)
        if (!share) connection.setRequestProperty("Connection", "close")
        // Always set, or HttpURLConnection claims the body is a submitted form.
        connection.setRequestProperty(
            "Content-Type",
            if (request.json != null) "application/json; charset=utf-8" else "text/plain; charset=utf-8",
        )
        request.headers.forEach(connection::setRequestProperty)
    }

    internal companion object {
        /** The TV closes connections after 5 idle seconds, so stop using them well before that. */
        const val MAX_IDLE_MS = 3_000L

        // One instance, because the platform does not share connections between different verifiers.
        private val acceptAnyHost = HostnameVerifier { _, _ -> true }

        /**
         * The TV's certificate does not verify (see openapi.yaml), so this traffic is encrypted but the
         * TV is not authenticated. Set per connection, so the host app's other HTTPS is unaffected.
         */
        private val acceptAnyCertificate: SSLContext by lazy {
            SSLContext.getInstance("TLS").apply { init(null, arrayOf(AcceptAnyCertificate), SecureRandom()) }
        }

        private fun newFactory(): SSLSocketFactory = acceptAnyCertificate.socketFactory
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
