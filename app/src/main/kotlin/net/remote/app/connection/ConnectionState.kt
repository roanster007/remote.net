package net.remote.app.connection

import firetv.FireTvClient

/** What the user should see while the app connects to the TV. */
sealed interface ConnectionState {
    /** Not connected, with the [problem] that caused it, or null if the user cancelled. */
    data class Disconnected(val problem: Problem? = null) : ConnectionState

    data object Connecting : ConnectionState

    /**
     * Asking for the MAC addresses, starting from the [saved] ones. Cancelling leads to [returnTo], or is not
     * possible if that is null, because the user has never been asked. [problem] is why saving failed, or null.
     */
    data class EnterDevices(
        val saved: Devices = Devices(),
        val returnTo: ConnectionState? = null,
        val problem: Problem? = null,
    ) : ConnectionState

    /** The TV is showing a PIN. [verifying] is true while the entered PIN is being checked. */
    data class EnterPin(val verifying: Boolean = false) : ConnectionState

    data object WrongPin : ConnectionState

    /**
     * Paired. Use [tv] for all commands until the app is closed. [problem] is why the last press of a
     * button or app tile failed, or null if it worked.
     */
    data class Connected(val tv: FireTvClient, val problem: Problem? = null) : ConnectionState

    /**
     * Paired, and typing text for the TV. [sending] is true while it is being sent. [problem] is why that
     * failed, or null.
     */
    data class EnterText(
        val tv: FireTvClient,
        val sending: Boolean = false,
        val problem: Problem? = null,
    ) : ConnectionState
}

enum class Problem { NO_PERMISSION, NOT_AMAZON, NO_TV_FOUND, UNREACHABLE, REJECTED, NO_VOLUME_DEVICE, VOLUME, OTHER }
