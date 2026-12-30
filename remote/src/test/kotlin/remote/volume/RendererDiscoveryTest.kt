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

class RendererDiscoveryTest {
    private val tv = FakeRenderer(volume = 7)
    private val responder = DatagramSocket(0, InetAddress.getLoopbackAddress())

    @After
    fun stop() {
        tv.close()
        responder.close()
    }

    /** Searches while [responses] are sent in answer to the first search packet. */
    private fun find(vararg responses: String, timeoutMs: Int = 2_000): Pair<Renderer?, String> {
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
        val found = RendererDiscovery.find(responder.localSocketAddress as InetSocketAddress, timeoutMs)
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
    fun `gives up when nothing usable answers in time`() {
        assertNull(find(timeoutMs = 200).first)
        assertNull(find("garbage", timeoutMs = 200).first)
    }
}
