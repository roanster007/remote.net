package net.remote.app.connection

import firetv.FireTvClient
import firetv.FireTvUnreachableException
import firetv.api.RemoteAction
import firetv.token.TokenStore
import firetv.transport.HttpRequest
import firetv.transport.HttpResponse
import firetv.transport.HttpTransport
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import remote.MacAddress
import remote.RemoteButton
import remote.volume.NoVolumeDeviceException
import remote.volume.VolumeControl

class TvConnectionTest {
    /** Accepts [pin] and, by default, answers everything else with "OK". */
    private class FakeTv(var pin: String = "1234") : HttpTransport {
        val calls = mutableListOf<String>()
        var lastToken: String? = null
        var lastJson: String? = null
        var failure: IOException? = null
        var status = 200

        /** Results for the next commands, before going back to "OK". */
        val pressResults = ArrayDeque<() -> HttpResponse>()

        override fun post(request: HttpRequest): HttpResponse {
            calls += request.url.substringAfterLast('/')
            lastToken = request.headers["X-Client-Token"]
            lastJson = request.json
            failure?.let { throw it }
            if (request.headers.containsKey("X-Client-Token")) pressResults.removeFirstOrNull()?.let { return it() }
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
        override fun clear() {
            token = null
        }
    }

    /** Holds work back until [runNext], to test what happens in between. */
    private class ManualDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks += block
        }
        val isIdle get() = tasks.isEmpty()
        fun runNext() = tasks.removeFirst().run()
    }

    private val tv = FakeTv()
    private class FakeDevices(var saved: Devices? = Devices()) : DeviceStore {
        var failure: IOException? = null
        override fun get(): Devices? = failure?.let { throw it } ?: saved
        override fun save(devices: Devices) {
            failure?.let { throw it }
            saved = devices
        }
    }

    private val store = FakeStore()
    private val devices = FakeDevices()
    private val volumeChanges = mutableListOf<Int>()
    private var muteToggles = 0
    private var volumeFailure: IOException? = null
    private val volume = object : VolumeControl {
        override fun change(steps: Int) {
            volumeChanges += steps
            volumeFailure?.let { throw it }
        }

        override fun toggleMute() {
            muteToggles++
            volumeFailure?.let { throw it }
        }
    }

    /** Ends the pause after a volume change. Already ended by default, so that other tests do not wait. */
    private var volumePause = CompletableDeferred(Unit)

    private fun connection(
        store: TokenStore = this.store,
        io: CoroutineContext = EmptyCoroutineContext,
        findTv: (MacAddress?) -> FireTvClient? = { FireTvClient("192.168.1.40", null, tv) },
    ) = TvConnection(CoroutineScope(Dispatchers.Unconfined), io, store, devices, volume, findTv, { volumePause.await() })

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

    private val timeout = { throw SocketTimeoutException("Read timed out") }
    private val badResponse = { HttpResponse(200, "") }
    private val invalidToken = {
        HttpResponse(403, """{"description":"Request unauthorized, contains invalid client token"}""")
    }

    /** Returns a connected remote, with the calls made while connecting forgotten. */
    private fun connected(io: CoroutineContext = EmptyCoroutineContext): TvConnection {
        store.token = "OLD"
        val connection = connection(io = io)
        connection.connect()
        (io as? ManualDispatcher)?.runNext()
        tv.calls.clear()
        return connection
    }

    private fun problemIn(connection: TvConnection) = (connection.state.value as ConnectionState.Connected).problem

    @Test
    fun `pressing a button sends its command with the stored token`() {
        val connection = connected()
        connection.press(RemoteButton.HOME)

        assertEquals(listOf("FireTV?action=home"), tv.calls)
        assertEquals("OLD", tv.lastToken)
        assertNull(problemIn(connection))
    }

    @Test
    fun `a press that fails is shown and never sent again`() {
        for ((result, problem) in listOf(timeout to Problem.OTHER, badResponse to Problem.REJECTED)) {
            val connection = connected()
            tv.pressResults += result
            connection.press(RemoteButton.LEFT)

            assertEquals(listOf("FireTV?action=dpad_left"), tv.calls)
            assertEquals(problem, problemIn(connection))
        }
    }

    @Test
    fun `the next press that works clears the problem`() {
        val connection = connected()
        tv.pressResults += timeout
        connection.press(RemoteButton.HOME)
        connection.press(RemoteButton.HOME)

        assertNull(problemIn(connection))
    }

    @Test
    fun `a sleeping TV is woken and gets the press it never received`() {
        val connection = connected()
        tv.pressResults += { throw FireTvUnreachableException("asleep") }
        connection.press(RemoteButton.LEFT)

        assertEquals(listOf("FireTV?action=dpad_left", "FireTVRemote", "FireTV?action=dpad_left"), tv.calls)
        assertNull(problemIn(connection))
    }

    @Test
    fun `an unreachable TV is not woken a second time`() {
        val connection = connected()
        tv.failure = FireTvUnreachableException("off")
        connection.press(RemoteButton.HOME)

        assertEquals(listOf("FireTV?action=home", "FireTVRemote"), tv.calls)
        assertEquals(Problem.UNREACHABLE, problemIn(connection))
    }

    @Test
    fun `an invalid token starts pairing, and the new token replaces the old one`() {
        val connection = connected()
        tv.pressResults += invalidToken
        connection.press(RemoteButton.HOME)
        assertEquals(ConnectionState.EnterPin(), connection.state.value)
        assertEquals(listOf("FireTV?action=home", "display"), tv.calls)

        connection.submitPin("1234")
        assertEquals("NEW", store.token)
        connection.press(RemoteButton.HOME)
        assertEquals("NEW", tv.lastToken)
    }

    @Test
    fun `quick presses are sent one at a time and in order`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        connection.press(RemoteButton.UP)
        connection.press(RemoteButton.SELECT)
        io.runNext()
        assertEquals(listOf("FireTV?action=dpad_up"), tv.calls)
        io.runNext()

        assertEquals(listOf("FireTV?action=dpad_up", "FireTV?action=select"), tv.calls)
    }

    @Test
    fun `presses waiting behind a failed one are dropped`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        connection.press(RemoteButton.UP)
        connection.press(RemoteButton.SELECT)
        tv.pressResults += timeout
        io.runNext()

        assertTrue(io.isIdle)
        assertEquals(Problem.OTHER, problemIn(connection))
        connection.press(RemoteButton.HOME)
        io.runNext()
        assertEquals("FireTV?action=home", tv.calls.last())
        assertNull(problemIn(connection))
    }

    @Test
    fun `a slow press cannot undo starting to pair again`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        connection.press(RemoteButton.HOME)
        connection.requestPin()
        io.runNext()
        assertEquals(ConnectionState.Connecting, connection.state.value)
        io.runNext()

        assertEquals(ConnectionState.EnterPin(), connection.state.value)
    }

    @Test
    fun `buttons do nothing unless connected`() {
        val connection = connection()
        connection.press(RemoteButton.HOME)

        assertTrue(tv.calls.isEmpty())
    }

    @Test
    fun `tapping an app launches it and stays on the remote`() {
        val connection = connected()
        connection.launchApp("com.netflix.ninja")

        assertEquals(listOf("com.netflix.ninja"), tv.calls)
        assertEquals("OLD", tv.lastToken)
        assertNull(problemIn(connection))
    }

    @Test
    fun `an app that fails to launch is not launched again and stays on the remote`() {
        val connection = connected()
        tv.pressResults += timeout
        connection.launchApp("com.netflix.ninja")

        assertEquals(listOf("com.netflix.ninja"), tv.calls)
        assertEquals(Problem.OTHER, problemIn(connection))
    }

    @Test
    fun `volume presses are sent in order, and not to the Fire TV`() {
        val connection = connected()
        connection.changeVolume(1)
        connection.changeVolume(-1)

        assertEquals(listOf(1, -1), volumeChanges)
        assertTrue(tv.calls.isEmpty())
        assertNull(problemIn(connection))
    }

    @Test
    fun `volume presses made while one is being sent become a single change`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        repeat(4) { connection.changeVolume(1) }
        io.runNext()
        assertEquals(listOf(1), volumeChanges)
        io.runNext()
        assertEquals(listOf(1, 3), volumeChanges)
        assertTrue(io.isIdle)

        // That change is done, so this is a new one.
        connection.changeVolume(-1)
        io.runNext()
        assertEquals(listOf(1, 3, -1), volumeChanges)
    }

    @Test
    fun `volume presses soon after a change wait, and become a single change`() {
        val connection = connected()
        volumePause = CompletableDeferred()
        repeat(4) { connection.changeVolume(1) }
        // The TV answered at once, so only the pause holds back the rest.
        assertEquals(listOf(1), volumeChanges)
        volumePause.complete(Unit)

        assertEquals(listOf(1, 3), volumeChanges)
    }

    @Test
    fun `volume presses still waiting when the user leaves the remote are dropped, and later ones work`() {
        val connection = connected()
        volumePause = CompletableDeferred()
        repeat(2) { connection.changeVolume(1) }
        connection.cancel()
        volumePause.complete(Unit)
        assertEquals(listOf(1), volumeChanges)

        connection.connect()
        connection.changeVolume(-1)
        assertEquals(listOf(1, -1), volumeChanges)
    }

    @Test
    fun `waiting volume presses that cancel out are not sent`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        for (steps in listOf(1, 1, -1)) connection.changeVolume(steps)
        io.runNext()

        assertTrue(io.isIdle)
        assertEquals(listOf(1), volumeChanges)
    }

    @Test
    fun `volume presses on either side of a mute are not combined`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        connection.changeVolume(1)
        connection.changeVolume(1)
        connection.toggleMute()
        connection.changeVolume(1)
        connection.changeVolume(1)
        repeat(2) { io.runNext() }
        assertEquals(listOf(1, 1) to 0, volumeChanges to muteToggles)
        io.runNext()
        assertEquals(listOf(1, 1) to 1, volumeChanges to muteToggles)
        io.runNext()
        assertEquals(listOf(1, 1, 2), volumeChanges)
        assertTrue(io.isIdle)
    }

    @Test
    fun `mute waits for the volume press before it, and is not sent to the Fire TV`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        connection.changeVolume(1)
        connection.toggleMute()
        io.runNext()
        assertEquals(listOf(1), volumeChanges)
        assertEquals(0, muteToggles)
        io.runNext()

        assertEquals(1, muteToggles)
        assertTrue(tv.calls.isEmpty())
        assertNull(problemIn(connection))
    }

    @Test
    fun `a failed mute is shown and not repeated`() {
        val connection = connected()
        volumeFailure = IOException("refused")
        connection.toggleMute()

        assertEquals(1, muteToggles)
        assertEquals(Problem.VOLUME, problemIn(connection))
    }

    @Test
    fun `mute does nothing unless connected`() {
        connection().toggleMute()

        assertEquals(0, muteToggles)
    }

    @Test
    fun `no volume device is shown as its own problem`() {
        val connection = connected()
        volumeFailure = NoVolumeDeviceException()
        connection.changeVolume(1)

        assertEquals(Problem.NO_VOLUME_DEVICE, problemIn(connection))
    }

    @Test
    fun `a failed volume press is shown and drops those waiting, but not other presses`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        volumeFailure = IOException("no renderer")
        connection.changeVolume(1)
        connection.changeVolume(1)
        connection.press(RemoteButton.HOME)
        io.runNext()
        assertEquals(listOf(1), volumeChanges)
        assertEquals(Problem.VOLUME, problemIn(connection))
        io.runNext()

        assertTrue(io.isIdle)
        assertEquals(listOf("FireTV?action=home"), tv.calls)

        volumeFailure = null
        connection.changeVolume(-1)
        io.runNext()
        assertEquals(listOf(1, -1), volumeChanges)
        assertNull(problemIn(connection))
    }

    @Test
    fun `a slow volume press cannot undo leaving the remote`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        connection.changeVolume(1)
        connection.cancel()
        io.runNext()

        assertEquals(ConnectionState.Disconnected(), connection.state.value)
    }

    @Test
    fun `volume does nothing unless connected`() {
        connection().changeVolume(1)

        assertTrue(volumeChanges.isEmpty())
    }

    private val fireTvMac = MacAddress.parse("74:D6:37:00:00:01")
    private val tvMac = MacAddress.parse("60:6D:C7:00:00:01")

    @Test
    fun `the first start asks for the devices, and pairs only after they are saved`() = runBlocking {
        devices.saved = null
        val searchedFor = mutableListOf<MacAddress?>()
        val connection = connection(findTv = { searchedFor += it; FireTvClient("192.168.1.40", null, tv) })
        assertEquals(false, connection.askForDevicesIfNeeded())
        assertEquals(ConnectionState.EnterDevices(), connection.state.value)
        assertEquals(false, connection.back())

        // Whatever leads to connecting, it asks first.
        connection.connect()
        assertEquals(ConnectionState.EnterDevices(), connection.state.value)
        assertTrue(searchedFor.isEmpty() && tv.calls.isEmpty())

        assertEquals(true, connection.saveDevices(Devices(fireTvMac, tvMac)))
        connection.connect()
        assertEquals(Devices(fireTvMac, tvMac), devices.saved)
        assertEquals(listOf(fireTvMac), searchedFor)
        assertEquals(ConnectionState.EnterPin(), connection.state.value)
    }

    @Test
    fun `leaving both addresses empty also counts as answered`() = runBlocking {
        devices.saved = null
        val connection = connection()
        connection.askForDevicesIfNeeded()
        connection.saveDevices(Devices())

        assertEquals(true, connection().askForDevicesIfNeeded())
    }

    @Test
    fun `editing can be cancelled from the remote and from the not connected screen`() {
        devices.saved = Devices(fireTvMac)
        val connection = connected()
        val remote = connection.state.value
        connection.editDevices()
        assertEquals(ConnectionState.EnterDevices(Devices(fireTvMac), remote), connection.state.value)
        assertTrue(connection.back())
        assertEquals(remote, connection.state.value)

        connection.cancel()
        connection.editDevices()
        assertTrue(connection.back())
        assertEquals(ConnectionState.Disconnected(), connection.state.value)
        assertEquals(Devices(fireTvMac), devices.saved)
    }

    @Test
    fun `changing only the TV returns to the remote, and changing the Fire TV pairs again`() = runBlocking {
        val connection = connected()
        val remote = connection.state.value
        connection.editDevices()
        assertEquals(false, connection.saveDevices(Devices(tv = tvMac)))
        assertEquals(remote, connection.state.value)
        assertEquals(Devices(tv = tvMac), devices.saved)
        assertEquals("OLD", store.token)

        connection.editDevices()
        assertEquals(true, connection.saveDevices(Devices(fireTvMac, tvMac)))
        assertNull(store.token)
        connection.connect()
        assertEquals(ConnectionState.EnterPin(), connection.state.value)
        connection.submitPin("1234")
        assertEquals("NEW", store.token)
    }

    @Test
    fun `entering the devices for the first time keeps an existing pairing`() = runBlocking {
        store.token = "OLD"
        devices.saved = null
        val connection = connection()
        connection.askForDevicesIfNeeded()
        connection.saveDevices(Devices(fireTvMac, tvMac))
        connection.connect()

        assertEquals("OLD", store.token)
        assertTrue(connection.state.value is ConnectionState.Connected)
    }

    @Test
    fun `changing the Fire TV after it was not found pairs, and saving without a change does not`() = runBlocking {
        store.token = "OLD"
        val connection = connection()
        connection.cancel()
        connection.editDevices()
        connection.saveDevices(Devices())
        assertEquals("OLD", store.token)

        connection.cancel()
        connection.editDevices()
        connection.saveDevices(Devices(fireTvMac))
        connection.connect()
        assertEquals(ConnectionState.EnterPin(), connection.state.value)
    }

    @Test
    fun `back while connecting to a changed Fire TV does not return to the previous one`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        connection.editDevices()
        io.runNext()
        CoroutineScope(Dispatchers.Unconfined).launch {
            if (connection.saveDevices(Devices(fireTvMac))) connection.connect()
        }
        // Checking the address, then saving it.
        repeat(2) { io.runNext() }
        assertEquals(ConnectionState.Connecting, connection.state.value)
        assertTrue(connection.back())
        io.runNext()

        assertEquals(ConnectionState.Disconnected(), connection.state.value)
    }

    @Test
    fun `a Fire TV address that is not Amazon's is refused, and nothing is saved`() = runBlocking {
        val connection = connected()
        connection.editDevices()
        assertEquals(false, connection.saveDevices(Devices(fireTv = tvMac)))

        assertEquals(Problem.NOT_AMAZON, (connection.state.value as ConnectionState.EnterDevices).problem)
        assertEquals(Devices(), devices.saved)
        assertEquals("OLD", store.token)

        assertEquals(true, connection.saveDevices(Devices(fireTvMac)))
    }

    @Test
    fun `devices that cannot be saved are kept on screen with the problem`() = runBlocking {
        val connection = connected()
        connection.editDevices()
        devices.failure = IOException("db")
        assertEquals(false, connection.saveDevices(Devices(fireTvMac)))

        val state = connection.state.value as ConnectionState.EnterDevices
        assertEquals(Problem.OTHER, state.problem)

        // Saving again still notices that the Fire TV changed.
        devices.failure = null
        assertEquals(true, connection.saveDevices(Devices(fireTvMac)))
    }

    @Test
    fun `devices that cannot be read are reported on connecting`() = runBlocking {
        devices.failure = IOException("db")
        val connection = connection()
        assertEquals(true, connection.askForDevicesIfNeeded())
        connection.connect()

        assertEquals(ConnectionState.Disconnected(Problem.OTHER), connection.state.value)
    }

    private fun typing(io: CoroutineContext = EmptyCoroutineContext) = connected(io).also { it.openKeyboard() }

    @Test
    fun `submitted text is sent as typed, then the remote is shown`() {
        val connection = typing()
        assertTrue(connection.state.value is ConnectionState.EnterText)
        assertTrue(tv.calls.isEmpty())
        connection.sendText("the crown ")

        assertEquals(listOf("keyboard"), tv.calls)
        assertEquals("""{"text":"the crown "}""", tv.lastJson)
        assertEquals("OLD", tv.lastToken)
        assertNull(problemIn(connection))
    }

    @Test
    fun `text that fails is not sent again and leaves the keyboard open`() {
        val connection = typing()
        tv.pressResults += timeout
        connection.sendText("hi")

        assertEquals(listOf("keyboard"), tv.calls)
        val state = connection.state.value as ConnectionState.EnterText
        assertEquals(Problem.OTHER, state.problem)
        assertEquals(false, state.sending)
    }

    @Test
    fun `an invalid token while sending text starts pairing, and back does not return to the remote`() {
        val connection = typing()
        tv.pressResults += invalidToken
        connection.sendText("hi")

        assertEquals(ConnectionState.EnterPin(), connection.state.value)
        assertTrue(connection.back())
        assertEquals(ConnectionState.Disconnected(), connection.state.value)
    }

    @Test
    fun `back closes the keyboard, also while sending`() {
        val io = ManualDispatcher()
        val connection = typing(io)
        connection.sendText("hi")
        assertEquals(true, (connection.state.value as ConnectionState.EnterText).sending)
        assertTrue(connection.back())
        assertTrue(connection.state.value is ConnectionState.Connected)
        io.runNext()

        assertTrue(connection.state.value is ConnectionState.Connected)
    }

    @Test
    fun `a press still being sent does not close the keyboard, and those behind it are sent`() {
        val io = ManualDispatcher()
        val connection = connected(io)
        connection.press(RemoteButton.DOWN)
        connection.press(RemoteButton.SELECT)
        connection.openKeyboard()
        io.runNext()
        io.runNext()

        assertEquals(listOf("FireTV?action=dpad_down", "FireTV?action=select"), tv.calls)
        assertTrue(connection.state.value is ConnectionState.EnterText)
    }

    @Test
    fun `back leaves the app from the remote, the first pairing screen and the not connected screen`() {
        assertEquals(false, connected().back())

        store.token = null
        val connection = connection()
        connection.connect()
        assertEquals(ConnectionState.EnterPin(), connection.state.value)
        assertEquals(false, connection.back())

        connection.cancel()
        assertEquals(false, connection.back())
    }

    @Test
    fun `back from pairing again returns to the working remote, also after a wrong PIN`() {
        val connection = connected()
        connection.requestPin()
        connection.submitPin("0000")
        connection.requestPin()
        assertTrue(connection.back())
        connection.press(RemoteButton.HOME)

        assertTrue(connection.state.value is ConnectionState.Connected)
        assertEquals("OLD", tv.lastToken)
    }

    @Test
    fun `back from pairing after a rejected token does not return to the remote`() {
        val connection = connected()
        tv.pressResults += invalidToken
        connection.press(RemoteButton.HOME)
        assertTrue(connection.back())

        assertEquals(ConnectionState.Disconnected(), connection.state.value)
    }

    @Test
    fun `back while connecting from the not connected screen returns there`() {
        val io = ManualDispatcher()
        val connection = connection(io = io)
        connection.connect()
        assertEquals(false, connection.back())
        connection.cancel()
        connection.connect()
        assertTrue(connection.back())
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
