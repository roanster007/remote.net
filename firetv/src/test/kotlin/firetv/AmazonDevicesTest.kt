package firetv

import org.junit.Assert.assertEquals
import org.junit.Test
import remote.MacAddress

class AmazonDevicesTest {
    private fun isAmazon(mac: String) = AmazonDevices.include(MacAddress.parse(mac)!!)

    @Test
    fun `addresses registered to Amazon are recognized, however they are written`() {
        assertEquals(true, isAmazon("74:D6:37:00:00:01"))
        assertEquals(true, isAmazon("f0-81-73-00-00-01"))
    }

    @Test
    fun `other addresses are not`() {
        // Sony, and an address that only contains an Amazon prefix further on.
        assertEquals(false, isAmazon("AC:9B:0A:00:00:01"))
        assertEquals(false, isAmazon("00:00:00:74:D6:37"))
    }
}
