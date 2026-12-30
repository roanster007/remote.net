package net.remote.app.connection

import firetv.FireTvClient
import firetv.FireTvUnreachableException
import firetv.api.RemoteAction
import firetv.token.TokenStore
import firetv.transport.HttpRequest
import firetv.transport.HttpResponse
import firetv.transport.HttpTransport
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvConnectionTest {
    /** Accepts [pin] and, by default, answers everything else with "OK". */
    private class FakeTv(var pin: String = "1234") : HttpTransport {
        val calls = mutableListOf<String>()
        var lastToken: String? = null
        var failure: IOException? = null
        var status = 200

        override fun post(request: HttpRequest): HttpResponse {
            calls += request.url.substringAfterLast('/')
            lastToken = request.headers["X-Client-Token"]
            failure?.let { throw it }
            val description = when {
                !request.url.endsWith("/pin/verify") -> "OK"
                request.json.orEmpty().contains(pin) -> "NEW"
                else -> ""
            }
            return HttpResponse(status, """{"description":"$description"}""")
        }
    }

    private class FakeStore(var token: String? = null, val failure: IOException? = null) : TokenStore {
        override fun get(): String? = failure?.let { throw it } ?: token
        override fun save(token: String) {
            this.token = token
        }
    }

    /** Holds work back until [runNext], to test what happens in between. */
    private class ManualDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks += block
        }
        fun runNext() = tasks.removeFirst().run()
    }

    private val tv = FakeTv()
    private val store = FakeStore()

    private fun connection(
        store: TokenStore = this.store,
        io: CoroutineContext = EmptyCoroutineContext,
        findTv: () -> FireTvClient? = { FireTvClient("192.168.1.40", null, tv) },
    ) = TvConnection(CoroutineScope(Dispatchers.Unconfined), io, store, findTv)

    @Test
    fun `stored token is used after waking the TV, without pairing`() {
        store.token = "OLD"
        val connection = connection()
        connection.connect()

        assertEquals(listOf("FireTVRemote"), tv.calls)
        (connection.state.value as ConnectionState.Connected).tv.remote.press(RemoteAction.HOME)
        assertEquals("OLD", tv.lastToken)
    }

    @Test
    fun `without a token the TV is woken and shows a PIN`() {
        val connection = connection()
        connection.connect()

        assertEquals(ConnectionState.EnterPin(), connection.state.value)
        assertEquals(listOf("FireTVRemote", "display"), tv.calls)
    }

    @Test
    fun `right PIN stores the token and connects with it`() {
        val connection = connection()
        connection.connect()
        connection.submitPin("1234")

        assertEquals("NEW", store.token)
        (connection.state.value as ConnectionState.Connected).tv.remote.press(RemoteAction.HOME)
        assertEquals("NEW", tv.lastToken)
    }

    @Test
    fun `wrong PIN waits for the user, and trying again shows a new PIN`() {
        val connection = connection()
        connection.connect()
        connection.submitPin("0000")

        assertEquals(ConnectionState.WrongPin, connection.state.value)
        assertNull(store.token)
        assertEquals(listOf("FireTVRemote", "display", "verify"), tv.calls)

        connection.requestPin()
        assertEquals(ConnectionState.EnterPin(), connection.state.value)
        assertEquals("display", tv.calls.last())
        connection.submitPin("1234")
        assertEquals("NEW", store.token)
    }

    @Test
    fun `cancelling after a wrong PIN disconnects without contacting the TV`() {
        val connection = connection()
        connection.connect()
        connection.submitPin("0000")
        val callsBefore = tv.calls.size
        connection.cancel()

        assertEquals(ConnectionState.Disconnected(), connection.state.value)
        assertEquals(callsBefore, tv.calls.size)
    }

    @Test
    fun `pairing again keeps the old token until the new PIN is accepted`() {
        store.token = "OLD"
        val connection = connection()
        connection.connect()
        connection.requestPin()
        connection.submitPin("0000")
        assertEquals("OLD", store.token)

        connection.requestPin()
        connection.submitPin("1234")
        assertEquals("NEW", store.token)
    }

    @Test
    fun `each failure is reported as its own problem`() {
        fun problemWhen(connection: TvConnection): Problem? {
            connection.connect()
            return (connection.state.value as ConnectionState.Disconnected).problem
        }

        assertEquals(Problem.NO_TV_FOUND, problemWhen(connection(findTv = { null })))
        assertEquals(Problem.OTHER, problemWhen(connection(findTv = { throw IOException("no network") })))
        assertEquals(Problem.OTHER, problemWhen(connection(store = FakeStore(failure = IOException("db")))))
        tv.status = 500
        assertEquals(Problem.REJECTED, problemWhen(connection()))
        tv.failure = FireTvUnreachableException("off")
        assertEquals(Problem.UNREACHABLE, problemWhen(connection()))
    }

    @Test
    fun `connecting again after a failure works`() {
        tv.failure = FireTvUnreachableException("off")
        val connection = connection()
        connection.connect()
        tv.failure = null
        connection.connect()

        assertEquals(ConnectionState.EnterPin(), connection.state.value)
    }

    @Test
    fun `progress is shown while connecting and while checking the PIN`() {
        val io = ManualDispatcher()
        val connection = connection(io = io)
        connection.connect()
        assertEquals(ConnectionState.Connecting, connection.state.value)
        io.runNext()

        connection.submitPin("1234")
        assertEquals(ConnectionState.EnterPin(verifying = true), connection.state.value)
        io.runNext()
        assertTrue(connection.state.value is ConnectionState.Connected)
    }

    @Test
    fun `a slow result cannot undo cancelling`() {
        val io = ManualDispatcher()
        val connection = connection(io = io)
        connection.connect()
        connection.cancel()
        io.runNext()

        assertEquals(ConnectionState.Disconnected(), connection.state.value)
    }

    @Test
    fun `denied permission is explained and nothing is sent`() {
        val connection = connection()
        connection.permissionDenied()

        assertEquals(ConnectionState.Disconnected(Problem.NO_PERMISSION), connection.state.value)
        assertTrue(tv.calls.isEmpty())
    }
}
