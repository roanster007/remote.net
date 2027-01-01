package remote.ssdp

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SsdpResponseTest {
    private fun response(vararg headers: String) =
        SsdpResponse.parse("192.168.1.40", "HTTP/1.1 200 OK\r\n${headers.joinToString("\r\n")}\r\n\r\n")

    @Test
    fun `header names are case insensitive, and values keep their colons`() {
        val response = response("Location: http://192.168.1.40:60000/x", "st:dial", "SERVER:  Cling/2.0 ")
        assertEquals("http://192.168.1.40:60000/x", response.location)
        assertEquals("dial", response.service)
        assertEquals("Cling/2.0", response.server)
    }

    @Test
    fun `MAC address is read from the WAKEUP header`() {
        assertEquals("FC:65:DE:00:00:01", response("WAKEUP: MAC=fc:65:de:00:00:01;Timeout=10").mac.toString())
        assertEquals("FC:65:DE:00:00:01", response("Wakeup: MAC=\"FC-65-DE-00-00-01\"").mac.toString())
        assertNull(response("WAKEUP: MAC=fc:65:de").mac)
        assertNull(response("SERVER: MAC=fc:65:de:00:00:01").mac)
    }

    @Test
    fun `garbage has no headers`() {
        val response = SsdpResponse.parse("192.168.1.40", "garbage")
        assertNull(response.location)
        assertNull(response.mac)
    }

    @Test
    fun `an unusable location is an error when it is fetched`() {
        for (response in listOf(response(), response("LOCATION: http://[bad"), response("LOCATION: file:///etc/hosts"))) {
            assertThrows(IOException::class.java) { response.fetchDescription() }
        }
    }
}
