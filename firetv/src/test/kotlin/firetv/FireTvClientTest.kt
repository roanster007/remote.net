package firetv

import firetv.api.RemoteAction
import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FireTvClientTest {
    private val tv = FakeTv()
    private val wakeUrl = "http://192.168.1.40:8009/apps/FireTVRemote"
    private val homeUrl = "https://192.168.1.40:8080/v1/FireTV?action=home"

    private fun pressHome() = tv.paired.remote.press(RemoteAction.HOME)

    @Test
    fun `wake posts to the wake port without credentials`() {
        tv.replies(201, "").unpaired.wake()

        val request = tv.requests.single()
        assertEquals(wakeUrl, request.url)
        assertNull(request.json)
        assertEquals(setOf("User-Agent"), request.headers.keys)
        assertFalse(request.keepAlive)
    }

    @Test
    fun `wake reports an error status`() {
        val error = assertThrows(FireTvRejectedException::class.java) { tv.replies(404, "").unpaired.wake() }
        assertEquals(404, error.status)
        assertNull(error.description)
    }

    @Test
    fun `sleeping TV is woken and the same command sent again`() {
        tv.refusesConnection().replies(201, "")
        pressHome()

        assertEquals(listOf(homeUrl, wakeUrl, homeUrl), tv.requests.map { it.url })
        assertSame(tv.requests[0], tv.requests[2])
    }

    @Test
    fun `retries with growing pauses while the service starts`() {
        tv.refusesConnection().replies(201, "").refusesConnection().refusesConnection()
        pressHome()

        assertEquals(listOf(250L, 500L, 1_000L), tv.sleeps)
        assertEquals(1, tv.requests.count { it.url == wakeUrl })
    }

    @Test
    fun `gives up when the service never starts`() {
        tv.refusesConnection().replies(201, "")
        repeat(FireTvConnection.RETRY_DELAYS_MS.size) { tv.refusesConnection() }

        assertThrows(FireTvUnreachableException::class.java) { pressHome() }
        assertEquals(FireTvConnection.RETRY_DELAYS_MS, tv.sleeps)
    }

    @Test
    fun `stops at once when the wake call cannot connect either`() {
        tv.refusesConnection().refusesConnection()

        assertThrows(FireTvUnreachableException::class.java) { pressHome() }
        assertEquals(2, tv.requests.size)
        assertTrue(tv.sleeps.isEmpty())
    }

    @Test
    fun `never repeats a command the TV may have received`() {
        val timeout = SocketTimeoutException("Read timed out")
        tv.fails(timeout)

        assertSame(timeout, assertThrows(IOException::class.java) { pressHome() })
        assertEquals(1, tv.requests.size)
    }

    @Test
    fun `error status is reported with the TV's description and not retried`() {
        tv.replies(400, """{"description":"Bad arguments supplied. Please check inputs."}""")

        val error = assertThrows(FireTvRejectedException::class.java) { pressHome() }
        assertEquals(400, error.status)
        assertEquals("Bad arguments supplied. Please check inputs.", error.description)
        assertEquals(1, tv.requests.size)
    }

    @Test
    fun `invalid client token has its own error and is not retried`() {
        tv.replies(403, """{"description":"Request unauthorized, contains invalid client token"}""")

        val error = assertThrows(FireTvInvalidTokenException::class.java) { pressHome() }
        assertEquals(403, error.status)
        assertEquals("Request unauthorized, contains invalid client token", error.description)
        assertEquals(1, tv.requests.size)
    }

    @Test
    fun `other 403s do not ask for pairing again`() {
        for (body in listOf("""{"description":"Request unauthorized, contains invalid api key"}""", "")) {
            tv.replies(403, body)
            val error = assertThrows(body, FireTvRejectedException::class.java) { pressHome() }
            assertFalse(body, error is FireTvInvalidTokenException)
            assertEquals(403, error.status)
        }
    }

    @Test
    fun `status 200 without OK is still an error`() {
        for (body in listOf("""{"description":"Nope"}""", "", "<html>")) {
            tv.replies(200, body)
            assertThrows(body, FireTvRejectedException::class.java) { pressHome() }
        }
    }

    @Test
    fun `commands need a token and send nothing without one`() {
        assertThrows(IllegalStateException::class.java) { tv.unpaired.remote.press(RemoteAction.HOME) }
        assertTrue(tv.requests.isEmpty())
    }

    @Test
    fun `withToken returns a client that can send commands`() {
        tv.unpaired.withToken("TOKEN").remote.press(RemoteAction.HOME)
        tv.assertCommand("/v1/FireTV?action=home", json = null)
    }

    @Test
    fun `host that would change the URL is refused`() {
        for (host in listOf("", "evil.com/x", "1.2.3.4:99", "a@b", "a b")) {
            assertThrows(host, IllegalArgumentException::class.java) { FireTvClient(host) }
        }
    }
}
