package remote.volume

import org.junit.Assert.assertEquals
import org.junit.Test
import remote.MacAddress
import remote.ssdp.SsdpResponse
import remote.ssdp.SsdpService

class RendererCandidatesTest {
    private val none = emptyList<String>()
    private val tvMac = MacAddress.parse("60:6D:C7:00:00:01")

    private fun RendererCandidates.addRenderer(ip: String, location: String) = add(
        SsdpResponse.parse(ip, "HTTP/1.1 200 OK\r\nLOCATION: $location\r\nST: ${SsdpService.MEDIA_RENDERER}\r\n\r\n"),
    ).map { it.location }

    private fun RendererCandidates.addDial(ip: String, mac: String) = add(
        SsdpResponse.parse(
            ip,
            "HTTP/1.1 200 OK\r\nLOCATION: http://x/dd.xml\r\nST: ${SsdpService.DIAL}\r\nWAKEUP: MAC=$mac;Timeout=60\r\n\r\n",
        ),
    ).map { it.location }

    @Test
    fun `without a MAC address every renderer is tried once`() {
        val candidates = RendererCandidates(null)
        assertEquals(listOf("http://a"), candidates.addRenderer("1.1.1.1", "http://a"))
        assertEquals(none, candidates.addRenderer("1.1.1.1", "http://a"))
        assertEquals(listOf("http://b"), candidates.addRenderer("1.1.1.2", "http://b"))
    }

    @Test
    fun `with a MAC address only the renderer at its IP address is tried, whichever answer comes first`() {
        val rendererFirst = RendererCandidates(tvMac)
        assertEquals(none, rendererFirst.addRenderer("1.1.1.1", "http://speaker"))
        assertEquals(none, rendererFirst.addRenderer("1.1.1.2", "http://tv"))
        assertEquals(none, rendererFirst.addDial("1.1.1.1", "60:6d:c7:00:00:99"))
        assertEquals(listOf("http://tv"), rendererFirst.addDial("1.1.1.2", "60:6d:c7:00:00:01"))

        val dialFirst = RendererCandidates(tvMac)
        assertEquals(none, dialFirst.addDial("1.1.1.2", "60-6d-c7-00-00-01"))
        assertEquals(none, dialFirst.addRenderer("1.1.1.1", "http://speaker"))
        assertEquals(listOf("http://tv"), dialFirst.addRenderer("1.1.1.2", "http://tv"))
    }
}
