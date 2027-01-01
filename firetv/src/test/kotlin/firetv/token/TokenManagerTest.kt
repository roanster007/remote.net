package firetv.token

import firetv.FakeTv
import firetv.FireTvRejectedException
import firetv.FireTvUnreachableException
import firetv.FireTvWrongPinException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenManagerTest {
    /** Stands in for the database. */
    private class FakeStore : TokenStore {
        var token: String? = null
        override fun get() = token
        override fun save(token: String) {
            this.token = token
        }
        override fun clear() {
            token = null
        }
    }

    private val tv = FakeTv()
    private val store = FakeStore()
    private val manager = TokenManager(tv.unpaired, store)

    @Test
    fun `getToken is null before pairing and does not contact the TV`() {
        assertNull(manager.getToken())
        assertTrue(tv.requests.isEmpty())
    }

    @Test
    fun `requestNewToken shows a PIN and keeps the existing token`() {
        store.token = "OLD"
        manager.requestNewToken("My phone")

        assertEquals("https://192.168.1.40:8080/v1/FireTV/pin/display", tv.requests.single().url)
        assertEquals("OLD", manager.getToken())
    }

    @Test
    fun `submitPin stores and returns the first token`() {
        tv.replies(200, """{"description":"NEW"}""")

        assertEquals("NEW", manager.submitPin("1234"))
        assertEquals("NEW", manager.getToken())
    }

    @Test
    fun `submitPin replaces the existing token`() {
        store.token = "OLD"
        tv.replies(200, """{"description":"NEW"}""")
        manager.submitPin("1234")

        assertEquals("NEW", manager.getToken())
    }

    @Test
    fun `wrong PIN keeps the existing token and can be tried again`() {
        store.token = "OLD"
        tv.replies(200, """{"description":""}""").replies(200, """{"description":"NEW"}""")

        assertThrows(FireTvWrongPinException::class.java) { manager.submitPin("0000") }
        assertEquals("OLD", manager.getToken())

        manager.submitPin("1234")
        assertEquals("NEW", manager.getToken())
    }

    @Test
    fun `other failures keep the existing token`() {
        store.token = "OLD"

        tv.refusesConnection().refusesConnection()
        assertThrows(FireTvUnreachableException::class.java) { manager.requestNewToken("My phone") }
        tv.replies(500, "")
        assertThrows(FireTvRejectedException::class.java) { manager.submitPin("1234") }

        assertEquals("OLD", manager.getToken())
    }

    @Test
    fun `failure to save is reported, not hidden`() {
        val diskFull = IOException("disk full")
        val broken = object : TokenStore {
            override fun clear() = Unit
            override fun get(): String? = null
            override fun save(token: String) = throw diskFull
        }
        tv.replies(200, """{"description":"NEW"}""")

        val error = assertThrows(IOException::class.java) {
            TokenManager(tv.unpaired, broken).submitPin("1234")
        }
        assertSame(diskFull, error)
    }
}
