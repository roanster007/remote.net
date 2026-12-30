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
import kotlin.io.path.createTempDirectory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the real HTTP client against servers on loopback. */
class UrlConnectionTransportTest {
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

    private fun httpsServer() = HttpsServer.create(InetSocketAddress(loopback, 0), 0)
        .apply { httpsConfigurator = HttpsConfigurator(tvCertificate) }

    /**
     * Sends requests to a fake TV and records which connection each arrived on. The TV answers with
     * [status], or drops the connection without answering if that is null.
     */
    private inner class ConnectionLog {
        var time = 1_000_000L
        var status: Int? = 200
        val connections = mutableListOf<Int>()
        private val transport = UrlConnectionTransport(1_000, 300) { time }
        private val server = httpsServer()

        init {
            server.createContext("/") { exchange ->
                // The client's port number is different for each connection.
                connections += exchange.remoteAddress.port
                status?.let { exchange.sendResponseHeaders(it, -1) }
                exchange.close()
            }
            server.start()
            cleanup += { server.stop(0) }
        }

        fun send(keepAlive: Boolean = true) = transport.post(
            HttpRequest("https://127.0.0.1:${server.address.port}/x", emptyMap(), json = null, keepAlive),
        )
    }

    @Test
    fun `requests within 3 seconds share a connection, even after an error status`() {
        val log = ConnectionLog()
        log.send()
        log.time += 2_999
        log.status = 403
        log.send()
        log.time += 2_999
        log.send()

        assertEquals(3, log.connections.size)
        assertEquals(1, log.connections.distinct().size)
    }

    @Test
    fun `a request after 3 idle seconds opens a new connection, which is then shared`() {
        val log = ConnectionLog()
        log.send()
        log.time += 3_000
        log.send()
        log.send()

        assertNotEquals(log.connections[0], log.connections[1])
        assertEquals(log.connections[1], log.connections[2])
    }

    @Test
    fun `a clock set back opens a new connection`() {
        val log = ConnectionLog()
        log.send()
        log.time -= 60_000
        log.send()

        assertEquals(2, log.connections.distinct().size)
    }

    @Test
    fun `requests without keepAlive never share, even with an open connection`() {
        val log = ConnectionLog()
        log.send()
        log.send(keepAlive = false)
        log.send(keepAlive = false)

        assertEquals(3, log.connections.distinct().size)
    }

    @Test
    fun `a shared connection that drops is not used again, and its request is not resent`() {
        val log = ConnectionLog()
        log.send()
        log.status = null
        val error = assertThrows(IOException::class.java) { log.send() }
        assertFalse(error is FireTvUnreachableException)
        assertEquals(2, log.connections.size)
        assertEquals(log.connections[0], log.connections[1])

        log.status = 200
        log.send()
        assertEquals(3, log.connections.size)
        assertNotEquals(log.connections[1], log.connections[2])
    }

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
        val server = httpsServer()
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

    private companion object {
        /** Self-signed. The JDK has no public API for creating certificates, so this uses its keytool. */
        val tvCertificate: SSLContext by lazy {
            val folder = createTempDirectory("tv-certificate").toFile()
            try {
                val file = File(folder, "tv.p12")
                val exit = ProcessBuilder(
                    File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-alias", "tv",
                    "-keyalg", "EC", "-dname", "CN=not-the-host", "-storetype", "PKCS12",
                    "-keystore", file.path, "-storepass", "password",
                ).redirectErrorStream(true).redirectOutput(File(folder, "keytool.log")).start().waitFor()
                assertEquals(0, exit)
                val password = "password".toCharArray()
                val keys = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, password) } }
                val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                    .apply { init(keys, password) }.keyManagers
                SSLContext.getInstance("TLS").apply { init(managers, null, null) }
            } finally {
                folder.deleteRecursively()
            }
        }
    }
}
