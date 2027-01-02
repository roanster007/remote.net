package net.remote.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import net.remote.app.connection.ConnectionState
import net.remote.app.connection.Devices
import remote.RemoteButton

/** What the user can do on each screen. */
class ConnectionActions(
    val connect: () -> Unit,
    /** Opens the screen that asks for the MAC addresses. */
    val editDevices: () -> Unit,
    val saveDevices: (Devices) -> Unit,
    val requestPin: () -> Unit,
    val submitPin: (String) -> Unit,
    val cancel: () -> Unit,
    val press: (RemoteButton) -> Unit,
    /** Raises the volume by this many steps, or lowers it if negative. */
    val changeVolume: (Int) -> Unit,
    val toggleMute: () -> Unit,
    /** Opens the app with this package name on the TV. */
    val launchApp: (String) -> Unit,
    val openKeyboard: () -> Unit,
    val sendText: (String) -> Unit,
    /** Goes to the previous screen, or leaves the app if there is none. */
    val back: () -> Unit,
)

/** Shows the screen for [state]. */
@Composable
fun RemoteApp(state: ConnectionState, actions: ConnectionActions) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                when (state) {
                    is ConnectionState.Disconnected -> DisconnectedScreen(
                        problem = state.problem,
                        onConnect = actions.connect,
                        onEditDevices = actions.editDevices,
                    )
                    is ConnectionState.EnterDevices -> DevicesScreen(
                        saved = state.saved,
                        canCancel = state.returnTo != null,
                        problem = state.problem,
                        onSave = actions.saveDevices,
                        onBack = actions.back,
                    )
                    ConnectionState.Connecting -> ConnectingPopup(onBack = actions.back)
                    is ConnectionState.EnterPin -> PairingScreen(
                        verifying = state.verifying,
                        wrongPin = false,
                        actions = actions,
                    )
                    ConnectionState.WrongPin -> PairingScreen(verifying = false, wrongPin = true, actions = actions)
                    is ConnectionState.Connected -> RemoteScreen(
                        problem = state.problem,
                        onLaunch = actions.launchApp,
                        onPress = actions.press,
                        onChangeVolume = actions.changeVolume,
                        onToggleMute = actions.toggleMute,
                        onOpenKeyboard = actions.openKeyboard,
                        onPairAgain = actions.requestPin,
                        onEditDevices = actions.editDevices,
                    )
                    is ConnectionState.EnterText -> KeyboardScreen(
                        sending = state.sending,
                        problem = state.problem,
                        onSubmit = actions.sendText,
                        onBack = actions.back,
                    )
                }
            }
        }
    }
}
