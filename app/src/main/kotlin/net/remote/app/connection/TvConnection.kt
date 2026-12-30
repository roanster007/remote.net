package net.remote.app.connection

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import remote.RemoteButton

/**
 * Finds the TV, wakes it, pairs with it if there is no stored token, and sends button presses.
 *
 * Call it from one thread. Blocking work runs on [io], and the result appears in [state].
 */
class TvConnection(
    private val scope: CoroutineScope,
    private val io: CoroutineContext,
    private val store: TokenStore,
    private val findTv: () -> FireTvClient?,
) {
    private val mutableState = MutableStateFlow<ConnectionState>(ConnectionState.Connecting)
    val state: StateFlow<ConnectionState> = mutableState.asStateFlow()

    private var tv: FireTvClient? = null
    private var job: Job? = null

    private val presses = SupervisorJob(scope.coroutineContext[Job])
    private val pressOrder = Mutex()

    /** Wakes the TV and connects with the stored token, or starts pairing if there is none. */
    fun connect() = run(ConnectionState.Connecting) {
        val found = findTv() ?: return@run ConnectionState.Disconnected(Problem.NO_TV_FOUND)
        tv = found
        found.wake()
        val token = TokenManager(found, store).getToken()
        if (token != null) ConnectionState.Connected(found.withToken(token)) else showPin(found)
    }

    /** Shows a new PIN on the TV. Any stored token is kept until the PIN is accepted. */
    fun requestPin() {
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

    /**
     * Sends [button] to the TV. Presses are sent one at a time, in order. If the TV no longer accepts the
     * token, starts pairing to replace it.
     *
     * A failed press is shown to the user and not sent again: the TV may have acted on it, and a lost press
     * is better than a double one.
     */
    fun press(button: RemoteButton) {
        scope.launch(presses) {
            pressOrder.withLock {
                val connected = state.value as? ConnectionState.Connected ?: return@launch
                try {
                    withContext(io) { connected.tv.press(button) }
                    mutableState.value = connected.copy(problem = null)
                } catch (_: FireTvInvalidTokenException) {
                    requestPin()
                } catch (e: IOException) {
                    // Drop the presses still waiting: acting on them later would surprise the user.
                    presses.cancelChildren()
                    mutableState.value = connected.copy(problem = problemFor(e))
                }
            }
        }
    }

    fun cancel() = disconnect(problem = null)

    fun permissionDenied() = disconnect(Problem.NO_PERMISSION)

    private fun disconnect(problem: Problem?) {
        job?.cancel()
        presses.cancelChildren()
        mutableState.value = ConnectionState.Disconnected(problem)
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
        presses.cancelChildren()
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
    }
}
