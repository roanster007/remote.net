package remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MacAddressTest {
    @Test
    fun `every common way of writing an address is the same address`() {
        for (text in listOf("74:d6:37:a5:00:01", "74-D6-37-A5-00-01", "74d637a50001", " 74:D6:37:A5:00:01 ")) {
            assertEquals("74:D6:37:A5:00:01", MacAddress.parse(text).toString())
            assertEquals(MacAddress.parse("74:D6:37:A5:00:01"), MacAddress.parse(text))
        }
    }

    @Test
    fun `anything else is refused`() {
        for (text in listOf("", "74:d6:37:a5:00", "74:d6:37:a5:00:01:02", "74:d6:37:a5:00:0g", "192.168.1.40")) {
            assertNull(text, MacAddress.parse(text))
        }
    }
}
