package remote.volume

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import remote.MacAddress
import remote.ssdp.SsdpSearch
import remote.ssdp.SsdpService

class RendererDiscoveryTest {
    private val tv = FakeRenderer(volume = 7)
    private val responder = DatagramSocket(0, InetAddress.getLoopbackAddress())

    @After
    fun stop() {
        tv.close()
        responder.close()
    }

    /** Searches while [responses] are sent in answer to the first search packet. */
    private fun find(vararg responses: String, mac: MacAddress? = null, timeoutMs: Int = 2_000): Pair<Renderer?, String> {
        var search = ""
        val answering = thread {
            val packet = DatagramPacket(ByteArray(4096), 4096)
            responder.receive(packet)
            search = String(packet.data, 0, packet.length)
            for (response in responses) {
                val bytes = response.toByteArray()
                responder.send(DatagramPacket(bytes, bytes.size, packet.socketAddress))
            }
        }
        val found = RendererDiscovery.find(mac, SsdpSearch(timeoutMs, responder.localSocketAddress as InetSocketAddress))
        answering.join()
        return found to search
    }

    private fun response(location: String) = "HTTP/1.1 200 OK\r\nEXT:\r\nLocation: $location\r\nST: x\r\n\r\n"

    @Test
    fun `finds the renderer and its relative control URL`() {
        val (renderer, search) = find(response(tv.location))

        assertEquals(7, renderer!!.volume())
        assertTrue(search.startsWith("M-SEARCH * HTTP/1.1\r\n"))
        assertTrue(search.contains("\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n"))
        assertTrue(search.endsWith("\r\n\r\n"))
    }

    @Test
    fun `skips answers that cannot be used`() {
        FakeRenderer(controlService = "ConnectionManager").use { withoutVolume ->
            val (renderer, _) = find(
                "garbage",
                response("http://[bad"),
                response("file:///etc/hosts"),
                response(withoutVolume.location),
                response(tv.location),
            )
            assertEquals(7, renderer!!.volume())
        }
    }

    @Test
    fun `finds the renderer with the wanted MAC address, and not another`() {
        val dial = "HTTP/1.1 200 OK\r\nST: ${SsdpService.DIAL}\r\nWAKEUP: MAC=60:6d:c7:00:00:01;Timeout=60\r\n\r\n"
        val right = MacAddress.parse("60:6D:C7:00:00:01")
        val wrong = MacAddress.parse("60:6D:C7:00:00:02")

        assertEquals(7, find(response(tv.location), dial, mac = right).first!!.volume())
        assertNull(find(response(tv.location), dial, mac = wrong, timeoutMs = 200).first)
    }

    @Test
    fun `gives up when nothing usable answers in time`() {
        assertNull(find(timeoutMs = 200).first)
        assertNull(find("garbage", timeoutMs = 200).first)
    }
}
