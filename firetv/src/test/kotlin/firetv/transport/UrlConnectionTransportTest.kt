package firetv.transport

import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import firetv.FireTvUnreachableException
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Runs the real HTTP client against servers on loopback. */
class UrlConnectionTransportTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val loopback: InetAddress = InetAddress.getLoopbackAddress()
    private val transport = UrlConnectionTransport(connectTimeoutMs = 1_000, readTimeoutMs = 300)
    private val cleanup = mutableListOf<() -> Unit>()

    @After
    fun stopServers() = cleanup.forEach { it() }

    private class Received(val method: String, val headers: Map<String, List<String>>, val body: String)

    /** Starts [server] with one canned response and returns the list its requests are recorded in. */
    private fun serve(server: HttpServer, status: Int, response: String): List<Received> {
        val received = mutableListOf<Received>()
        server.createContext("/") { exchange ->
            received += Received(
                exchange.requestMethod,
                exchange.requestHeaders.toMap(),
                exchange.requestBody.readBytes().decodeToString(),
            )
            val bytes = response.toByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        cleanup += { server.stop(0) }
        return received
    }

    private fun httpServer() = HttpServer.create(InetSocketAddress(loopback, 0), 0)

    private fun request(port: Int, json: String? = null, scheme: String = "http") =
        HttpRequest("$scheme://127.0.0.1:$port/x", mapOf("X-Api-Key" to "key"), json)

    @Test
    fun `sends JSON as a POST with its content type`() {
        val server = httpServer()
        val received = serve(server, 200, "é")

        val response = transport.post(request(server.address.port, """{"text":"é"}"""))

        assertEquals(200, response.status)
        assertEquals("é", response.body)
        val sent = received.single()
        assertEquals("POST", sent.method)
        assertEquals("""{"text":"é"}""", sent.body)
        assertEquals(listOf("application/json; charset=utf-8"), sent.headers["Content-type"])
        assertEquals(listOf("key"), sent.headers["X-api-key"])
    }

    @Test
    fun `request without a body is not sent as a form`() {
        val server = httpServer()
        val received = serve(server, 200, "")

        assertEquals("", transport.post(request(server.address.port)).body)
        val sent = received.single()
        assertEquals(listOf("0"), sent.headers["Content-length"])
        assertEquals(listOf("text/plain; charset=utf-8"), sent.headers["Content-type"])
    }

    @Test
    fun `error status is returned with its body, not thrown`() {
        val withBody = httpServer().also { serve(it, 400, "bad") }
        val withoutBody = httpServer().also { serve(it, 401, "") }

        assertEquals("bad", transport.post(request(withBody.address.port)).body)
        val response = transport.post(request(withoutBody.address.port))
        assertEquals(401, response.status)
        assertEquals("", response.body)
    }

    @Test
    fun `accepts the TV's self-signed certificate without changing global HTTPS`() {
        val defaultFactory = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory()
        val server = HttpsServer.create(InetSocketAddress(loopback, 0), 0)
        server.httpsConfigurator = HttpsConfigurator(selfSignedContext())
        serve(server, 200, "secure")

        assertEquals("secure", transport.post(request(server.address.port, scheme = "https")).body)
        assertTrue(defaultFactory === javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory())
    }

    @Test
    fun `refused connection is unreachable`() {
        val closedPort = ServerSocket(0, 1, loopback).use { it.localPort }
        assertThrows(FireTvUnreachableException::class.java) { transport.post(request(closedPort)) }
    }

    @Test
    fun `failed TLS handshake is unreachable`() {
        val server = rawServer { it.close() }
        assertThrows(FireTvUnreachableException::class.java) {
            transport.post(request(server.localPort, scheme = "https"))
        }
    }

    @Test
    fun `dropped connection fails without sending the request again`() {
        val requests = AtomicInteger()
        val server = rawServer { socket ->
            val reader = socket.getInputStream().bufferedReader()
            do { val line = reader.readLine() } while (!line.isNullOrEmpty())
            requests.incrementAndGet()
            socket.close()
        }

        val error = assertThrows(IOException::class.java) { transport.post(request(server.localPort)) }

        assertFalse(error is FireTvUnreachableException)
        assertEquals(1, requests.get())
    }

    @Test
    fun `slow response is a timeout, not unreachable`() {
        val server = rawServer { /* Accepts, then never answers. */ }
        assertThrows(SocketTimeoutException::class.java) { transport.post(request(server.localPort)) }
    }

    private fun rawServer(onConnect: (java.net.Socket) -> Unit): ServerSocket {
        val server = ServerSocket(0, 50, loopback)
        cleanup += { server.close() }
        thread(isDaemon = true) {
            try {
                while (true) onConnect(server.accept())
            } catch (_: IOException) {
                // The test closed the server.
            }
        }
        return server
    }

    /** The JDK has no public API for creating certificates, so use its keytool. */
    private fun selfSignedContext(): SSLContext {
        val file = File(folder.root, "tv.p12")
        val exit = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-alias", "tv",
            "-keyalg", "EC", "-dname", "CN=not-the-host", "-storetype", "PKCS12",
            "-keystore", file.path, "-storepass", "password",
        ).redirectErrorStream(true).redirectOutput(File(folder.root, "keytool.log")).start().waitFor()
        assertEquals(0, exit)
        val password = "password".toCharArray()
        val keys = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, password) } }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            .apply { init(keys, password) }.keyManagers
        return SSLContext.getInstance("TLS").apply { init(managers, null, null) }
    }
}
