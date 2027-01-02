package net.remote.app.connection

import firetv.AmazonDevices
import firetv.FireTvClient
import firetv.FireTvInvalidTokenException
import firetv.FireTvRejectedException
import firetv.FireTvUnreachableException
import firetv.FireTvWrongPinException
import firetv.press
import firetv.token.TokenManager
import firetv.token.TokenStore
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import remote.MacAddress
import remote.RemoteButton
import remote.volume.NoVolumeDeviceException
import remote.volume.VolumeControl

/**
 * Asks which devices to use, finds the TV, wakes it, pairs with it if there is no stored token, and sends commands to it.
 *
 * Call it from one thread. Blocking work runs on [io], and the result appears in [state].
 */
class TvConnection(
    private val scope: CoroutineScope,
    private val io: CoroutineContext,
    private val store: TokenStore,
    private val devices: DeviceStore,
    private val volume: VolumeControl,
    private val findTv: (MacAddress?) -> FireTvClient?,
    /** Passes the time between two volume changes. */
    private val volumePause: suspend () -> Unit = { delay(VOLUME_PAUSE_MS) },
) {
    private val mutableState = MutableStateFlow<ConnectionState>(ConnectionState.Connecting)
    val state: StateFlow<ConnectionState> = mutableState.asStateFlow()

    private var tv: FireTvClient? = null
    private var job: Job? = null

    /** Where Back leads from connecting and pairing, or null if the app opened there. */
    private var backTo: ConnectionState? = null

    private val presses = SupervisorJob(scope.coroutineContext[Job])
    private val pressOrder = Mutex()

    // Apart from the other presses: volume goes to another device, and searching for it must not hold those up.
    private val volumePresses = SupervisorJob(scope.coroutineContext[Job])
    private val volumeOrder = Mutex()

    /** The volume change that is waiting to be sent, which further presses can still join. Null if there is none. */
    private var openBatch: VolumeBatch? = null

    /** Runs for a short time after each volume change. The next one waits for it. */
    private var volumeGap: Job? = null

    /** Volume presses that are sent as one change. */
    private class VolumeBatch(var steps: Int)

    /** Asks for the devices if that was never done. Returns whether the app can connect without asking. */
    suspend fun askForDevicesIfNeeded(): Boolean {
        val known = try {
            withContext(io) { devices.get() != null }
        } catch (_: IOException) {
            // Connecting reads them again, and shows the problem.
            true
        }
        if (!known) show(ConnectionState.EnterDevices())
        return known
    }

    /** Lets the user change the devices, from the remote or the not connected screen. */
    fun editDevices() {
        val returnTo = when (val current = state.value) {
            is ConnectionState.Connected -> current.copy(problem = null)
            is ConnectionState.Disconnected -> ConnectionState.Disconnected()
            else -> return
        }
        run(returnTo) { ConnectionState.EnterDevices(devices.get() ?: Devices(), returnTo) }
    }

    /**
     * Saves [entered], unless its Fire TV address is not one of Amazon's. Searching trusts the address, so this is
     * the only check. Returns whether the app should now connect. If not, the problem is shown, or the remote is shown
     * again because it already controls the right Fire TV. A changed Fire TV has to be paired again. The volume uses a changed TV from its next press.
     */
    suspend fun saveDevices(entered: Devices): Boolean {
        val asking = state.value as? ConnectionState.EnterDevices ?: return false
        if (entered.fireTv != null && !withContext(io) { AmazonDevices.include(entered.fireTv) }) {
            show(asking.copy(problem = Problem.NOT_AMAZON))
            return false
        }
        // Entering the addresses for the first time is not a change, and keeps the token of an earlier version.
        val otherFireTv = asking.returnTo != null && entered.fireTv != asking.saved.fireTv
        try {
            withContext(io) {
                devices.save(entered)
                // The token belongs to the previous Fire TV, so this makes the app pair with the new one.
                if (otherFireTv) store.clear()
            }
        } catch (e: IOException) {
            // The screen keeps what was typed. The saved addresses are still the old ones.
            show(asking.copy(problem = problemFor(e)))
            return false
        }
        if (asking.returnTo is ConnectionState.Connected && !otherFireTv) {
            show(asking.returnTo)
            return false
        }
        // Not back to a remote for the previous Fire TV.
        backTo = asking.returnTo?.let { ConnectionState.Disconnected() }
        return true
    }

    /**
     * Wakes the TV and connects with the stored token, or starts pairing if there is none. Asks for the devices
     * first if that was never done.
     */
    fun connect() {
        if (state.value is ConnectionState.Disconnected) backTo = ConnectionState.Disconnected()
        run(ConnectionState.Connecting) {
            val wanted = devices.get() ?: return@run ConnectionState.EnterDevices()
            val found = findTv(wanted.fireTv) ?: return@run ConnectionState.Disconnected(Problem.NO_TV_FOUND)
            tv = found
            found.wake()
            val token = TokenManager(found, store).getToken()
            if (token != null) ConnectionState.Connected(found.withToken(token)) else showPin(found)
        }
    }

    /** Shows a new PIN on the TV. Any stored token is kept until the PIN is accepted. */
    fun requestPin() {
        (state.value as? ConnectionState.Connected)?.let { backTo = it.copy(problem = null) }
        askForPin()
    }

    private fun askForPin() {
        val tv = tv ?: return connect()
        run(ConnectionState.Connecting) { showPin(tv) }
    }

    fun submitPin(pin: String) {
        val tv = tv ?: return connect()
        run(ConnectionState.EnterPin(verifying = true)) {
            try {
                ConnectionState.Connected(tv.withToken(TokenManager(tv, store).submitPin(pin)))
            } catch (_: FireTvWrongPinException) {
                ConnectionState.WrongPin
            }
        }
    }

    fun press(button: RemoteButton) = send { it.press(button) }

    /** Opens the app with this package name on the TV. The remote stays on screen. */
    fun launchApp(packageName: String) = send { it.apps.launch(packageName) }

    /**
     * Sends the [command] of a button or app tile to the TV. These presses are sent one at a time, in order. If the TV no longer accepts the
     * token, starts pairing to replace it.
     *
     * A failed press is shown to the user and not sent again: the TV may have acted on it, and a lost press
     * is better than a double one.
     */
    private fun send(command: (FireTvClient) -> Unit) {
        scope.launch(presses) {
            pressOrder.withLock {
                val tv = when (val current = state.value) {
                    is ConnectionState.Connected -> current.tv
                    // Pressed just before opening the keyboard.
                    is ConnectionState.EnterText -> current.tv
                    else -> return@launch
                }
                try {
                    withContext(io) { command(tv) }
                    showPressResult(problem = null)
                } catch (_: FireTvInvalidTokenException) {
                    // Not back to the remote, whose buttons no longer work.
                    backTo = ConnectionState.Disconnected()
                    askForPin()
                } catch (e: IOException) {
                    // Drop the presses still waiting: acting on them later would surprise the user.
                    presses.cancelChildren()
                    showPressResult(problemFor(e))
                }
            }
        }
    }

    /**
     * Raises the volume by [steps], or lowers it if negative. Like other presses, a failed one is not repeated.
     *
     * The first press is sent at once. Those that follow closely, or while the TV is still busy, are added up and sent
     * as a single change, because many quick requests overload some TVs.
     */
    fun changeVolume(steps: Int) {
        if (state.value !is ConnectionState.Connected) return
        val batch = openBatch
        if (batch != null) {
            batch.steps += steps
        } else {
            startVolumeBatch(steps)
        }
    }

    private fun startVolumeBatch(steps: Int) {
        val batch = VolumeBatch(steps)
        openBatch = batch
        sendVolume {
            volumeGap?.join()
            // Close it before sending, so that later presses start a new one. A mute may have closed it already.
            if (openBatch === batch) openBatch = null
            if (batch.steps != 0) {
                withContext(io) { volume.change(batch.steps) }
                volumeGap = scope.launch { volumePause() }
            }
        }
    }

    fun toggleMute() {
        if (state.value !is ConnectionState.Connected) return
        // Volume presses after this one must not be added to those before it.
        openBatch = null
        sendVolume { withContext(io) { volume.toggleMute() } }
    }

    /** Runs volume and mute presses one at a time, in order. */
    private fun sendVolume(command: suspend () -> Unit) {
        scope.launch(volumePresses) {
            volumeOrder.withLock {
                try {
                    command()
                    showPressResult(problem = null)
                } catch (e: IOException) {
                    // Drop the presses still waiting: each could search for seconds and fail as well.
                    dropWaitingVolume()
                    showPressResult(if (e is NoVolumeDeviceException) Problem.NO_VOLUME_DEVICE else Problem.VOLUME)
                }
            }
        }
    }

    private fun dropWaitingPresses() {
        presses.cancelChildren()
        dropWaitingVolume()
    }

    private fun dropWaitingVolume() {
        volumePresses.cancelChildren()
        openBatch = null
    }

    /** Only on the remote itself: a late result must not close the keyboard. */
    private fun showPressResult(problem: Problem?) {
        (state.value as? ConnectionState.Connected)?.let { mutableState.value = it.copy(problem = problem) }
    }

    fun openKeyboard() {
        (state.value as? ConnectionState.Connected)?.let { mutableState.value = ConnectionState.EnterText(it.tv) }
    }

    /**
     * Sends [text] to the TV, then returns to the remote. If that fails, the keyboard stays open so that the
     * user can decide whether to send it again.
     */
    fun sendText(text: String) {
        val typing = state.value as? ConnectionState.EnterText ?: return
        // Used if the token turns out to be invalid and this leads to pairing.
        backTo = ConnectionState.Disconnected()
        run(typing.copy(sending = true, problem = null)) {
            try {
                typing.tv.text.send(text)
                ConnectionState.Connected(typing.tv)
            } catch (e: FireTvInvalidTokenException) {
                showPin(tv ?: throw e)
            } catch (e: IOException) {
                typing.copy(problem = problemFor(e))
            }
        }
    }

    /** Goes to the previous screen. Returns false if there is none, so that the app should be left. */
    fun back(): Boolean {
        val target = when (val current = state.value) {
            is ConnectionState.EnterText -> ConnectionState.Connected(current.tv)
            is ConnectionState.EnterDevices -> current.returnTo
            ConnectionState.Connecting, is ConnectionState.EnterPin -> backTo
            ConnectionState.WrongPin -> backTo ?: ConnectionState.Disconnected()
            is ConnectionState.Connected, is ConnectionState.Disconnected -> null
        }
        target?.let(::show)
        return target != null
    }

    fun cancel() = show(ConnectionState.Disconnected())

    fun permissionDenied() = show(ConnectionState.Disconnected(Problem.NO_PERMISSION))

    /** Shows [state] now, ignoring the result of whatever is still running. */
    private fun show(state: ConnectionState) {
        job?.cancel()
        dropWaitingPresses()
        mutableState.value = state
    }

    private fun showPin(tv: FireTvClient): ConnectionState {
        TokenManager(tv, store).requestNewToken(FRIENDLY_NAME)
        return ConnectionState.EnterPin()
    }

    /**
     * Shows [during] while [action] runs, then the state it returns. Starting again or cancelling drops
     * the result of an earlier action, so a slow reply cannot replace a newer screen.
     */
    private fun run(during: ConnectionState, action: () -> ConnectionState) {
        job?.cancel()
        dropWaitingPresses()
        mutableState.value = during
        job = scope.launch {
            mutableState.value = try {
                withContext(io) { action() }
            } catch (e: IOException) {
                ConnectionState.Disconnected(problemFor(e))
            }
        }
    }

    private fun problemFor(e: IOException) = when (e) {
        is FireTvUnreachableException -> Problem.UNREACHABLE
        is FireTvRejectedException -> Problem.REJECTED
        else -> Problem.OTHER
    }

    private companion object {
        const val FRIENDLY_NAME = "remote.net"

        /** Long enough to combine quick taps, and short enough that the volume seems to follow them. */
        const val VOLUME_PAUSE_MS = 250L
    }
}
