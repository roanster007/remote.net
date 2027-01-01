package remote.ssdp

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SsdpSearchTest {
    private val device = DatagramSocket(0, InetAddress.getLoopbackAddress())

    @After
    fun stop() = device.close()

    private fun search(timeoutMs: Int) = SsdpSearch(timeoutMs, device.localSocketAddress as InetSocketAddress)

    /** Answers every request, and keeps repeating the answer to the first one if [flood] is set. */
    private fun answer(requests: MutableList<String> = mutableListOf(), flood: Boolean = false) = thread(isDaemon = true) {
        try {
            while (true) {
                val packet = DatagramPacket(ByteArray(1024), 1024)
                device.receive(packet)
                synchronized(requests) { requests += String(packet.data, 0, packet.length) }
                val reply = "HTTP/1.1 200 OK\r\nSERVER: fake\r\n\r\n".toByteArray()
                do {
                    device.send(DatagramPacket(reply, reply.size, packet.socketAddress))
                    if (flood) Thread.sleep(10)
                } while (flood)
            }
        } catch (_: SocketException) {
            // The test ended.
        }
    }

    private fun millis(action: () -> Unit): Long {
        val start = System.nanoTime()
        action()
        return (System.nanoTime() - start) / 1_000_000
    }

    @Test
    fun `each service is searched for twice, and all answers are offered`() {
        val requests = mutableListOf<String>()
        answer(requests)
        var answers = 0
        assertNull(search(300).find("a", "b") { answers++; null })

        assertEquals(4, answers)
        synchronized(requests) {
            assertEquals(2, requests.count { "\r\nST: a\r\n" in it })
            assertEquals(2, requests.count { "\r\nST: b\r\n" in it })
            assertTrue(requests.all { it.startsWith("M-SEARCH * HTTP/1.1\r\n") && it.endsWith("\r\n\r\n") })
        }
    }

    @Test
    fun `the search ends at the first result`() {
        answer()
        assertTrue(millis { assertEquals("fake", search(5_000).find("a") { it.server }) } < 2_000)
    }

    @Test
    fun `silence ends at the timeout`() {
        assertTrue(millis { assertNull(search(200).find("a") { it }) } in 150..2_000)
    }

    @Test
    fun `constant traffic cannot extend the timeout`() {
        answer(flood = true)
        assertTrue(millis { assertNull(search(300).find("a") { null }) } < 2_000)
    }

    @Test
    fun `a timeout that would wait forever is refused`() {
        assertThrows(IllegalArgumentException::class.java) { SsdpSearch(0) }
    }
}
