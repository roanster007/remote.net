package net.remote.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import firetv.api.FireTvApp
import net.remote.app.connection.ConnectionState
import remote.RemoteButton

/** What the user can do on each screen. */
class ConnectionActions(
    val connect: () -> Unit,
    val requestPin: () -> Unit,
    val submitPin: (String) -> Unit,
    val cancel: () -> Unit,
    val press: (RemoteButton) -> Unit,
    /** Raises the volume by this many steps, or lowers it if negative. */
    val changeVolume: (Int) -> Unit,
    val toggleMute: () -> Unit,
    val launchApp: (FireTvApp) -> Unit,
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
                    is ConnectionState.Disconnected -> DisconnectedScreen(state.problem, actions.connect)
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
