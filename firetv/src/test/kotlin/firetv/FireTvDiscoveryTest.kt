package firetv

import com.sun.net.httpserver.HttpServer
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import remote.MacAddress
import remote.ssdp.SsdpResponse
import remote.ssdp.SsdpSearch

/** Tests against a fake device on loopback. */
class FireTvDiscoveryTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val cling = "SERVER: Linux/3.10.54 UPnP/1.0 Cling/2.0"

    private fun response(vararg headers: String, ip: String = "192.168.1.40") =
        SsdpResponse.parse(ip, "HTTP/1.1 200 OK\r\n${headers.joinToString("\r\n")}\r\n\r\n")

    private fun matches(vararg headers: String) = FireTvDiscovery.looksLikeFireTv(response(*headers))

    @Test
    fun `each sign matches on its own`() {
        assertEquals(true, matches(cling))
        assertEquals(true, matches("LOCATION: http://192.168.1.40:60000/upnp/dev/abc/desc"))
        assertEquals(true, matches("WAKEUP: MAC=fc:65:de:00:00:01;Timeout=10"))
    }

    @Test
    fun `other devices do not match`() {
        assertEquals(false, matches("SERVER: Linux UPnP/1.0 Sony-BDV/2.0", "LOCATION: http://192.168.1.9:8008/dd.xml"))
        assertEquals(false, matches("WAKEUP: MAC=60:6D:C7:00:00:01"))
        assertEquals(false, matches("garbage"))
    }

    @Test
    fun `WiFi Direct address is never returned`() {
        fun lanAddress(vararg headers: String) = FireTvDiscovery.lanAddress(response(*headers, ip = "192.168.49.1"))
        assertNull(lanAddress())
        assertNull(lanAddress("LOCATION: http://192.168.49.1:60000/x"))
        assertEquals("192.168.1.40", lanAddress("LOCATION: http://192.168.1.40:60000/x"))
    }

    @Test
    fun `bad location falls back to the sender`() {
        assertEquals("192.168.1.40", FireTvDiscovery.lanAddress(response("LOCATION: http://not a url")))
        assertEquals("192.168.1.40", FireTvDiscovery.lanAddress(response("LOCATION: http://tv.local/x")))
    }

    /** Runs a discovery against a fake device, which answers twice as it is asked twice. */
    private fun discover(
        manufacturer: String,
        status: Int = 200,
        server: String = cling,
        mac: String? = null,
        timeoutMs: Int = 300,
    ): List<FireTvDiscovery.Device> {
        val xml = ("<root><device><friendlyName>Tom &amp; Jo&apos;s Fire TV</friendlyName>" +
            "<manufacturer>$manufacturer</manufacturer></device></root>").toByteArray()
        val http = HttpServer.create(InetSocketAddress(loopback, 0), 0)
        http.createContext("/desc") { exchange ->
            exchange.sendResponseHeaders(status, xml.size.toLong())
            exchange.responseBody.use { it.write(xml) }
        }
        http.start()
        try {
            DatagramSocket(0, loopback).use { socket ->
                val reply = ("HTTP/1.1 200 OK\r\n$server\r\nWAKEUP: MAC=60:6d:c7:00:00:01;Timeout=35\r\n" +
                    "LOCATION: http://127.0.0.1:${http.address.port}/desc\r\n\r\n").toByteArray()
                thread(isDaemon = true) {
                    try {
                        while (true) {
                            val request = DatagramPacket(ByteArray(1024), 1024)
                            socket.receive(request)
                            socket.send(DatagramPacket(reply, reply.size, request.socketAddress))
                        }
                    } catch (_: SocketException) {
                        // The test ended.
                    }
                }
                val search = SsdpSearch(timeoutMs, socket.localSocketAddress as InetSocketAddress)
                return FireTvDiscovery.discover(mac?.let(MacAddress::parse), search) {}
            }
        } finally {
            http.stop(0)
        }
    }

    @Test
    fun `an Amazon device is found once, with its name`() {
        val found = discover("Amazon").single()
        assertEquals("127.0.0.1", found.ip)
        assertEquals("Tom & Jo's Fire TV", found.name)
        assertEquals(true, found.verified)
    }

    @Test
    fun `a Cling device from another vendor is rejected`() {
        assertEquals(0, discover("Acme").size)
    }

    @Test
    fun `a wanted MAC address is trusted whatever the device looks like, and ends the search`() {
        val start = System.nanoTime()
        val found = discover("Acme", server = "SERVER: other", mac = "60:6D:C7:00:00:01", timeoutMs = 5_000)
        assertEquals("127.0.0.1", found.single().ip)
        assertTrue(System.nanoTime() - start < 2_000_000_000L)

        assertEquals(0, discover("Acme", server = "SERVER: other").size)
    }

    @Test
    fun `another MAC address is ignored even if it looks like a Fire TV`() {
        assertEquals(0, discover("Amazon", mac = "60:6D:C7:00:00:02").size)
    }

    @Test
    fun `a device is still returned, unverified, when its description fails`() {
        val found = discover("Amazon", status = 500).single()
        assertNull(found.name)
        assertEquals(false, found.verified)
    }
}
