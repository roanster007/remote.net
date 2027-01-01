package net.remote.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import net.remote.app.connection.ConnectionViewModel
import net.remote.app.ui.ConnectionActions
import net.remote.app.ui.RemoteApp

class MainActivity : ComponentActivity() {
    private val viewModel by viewModels<ConnectionViewModel>()

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.connection.connect() else viewModel.connection.permissionDenied()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so the system bars need light icons even in the system's light mode.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))

        val connection = viewModel.connection
        val actions = ConnectionActions(
            connect = ::connect,
            editDevices = connection::editDevices,
            saveDevices = { lifecycleScope.launch { if (connection.saveDevices(it)) connect() } },
            requestPin = connection::requestPin,
            submitPin = connection::submitPin,
            cancel = connection::cancel,
            press = connection::press,
            changeVolume = connection::changeVolume,
            toggleMute = connection::toggleMute,
            launchApp = connection::launchApp,
            openKeyboard = connection::openKeyboard,
            sendText = connection::sendText,
            back = { if (!connection.back()) moveTaskToBack(true) },
        )
        setContent {
            val state by connection.state.collectAsState()
            RemoteApp(state, actions)
        }
        lifecycleScope.launch { if (viewModel.start()) connect() }
    }

    /** Android 17 and later need the user's permission before the app can reach the TV. */
    private fun connect() {
        if (Build.VERSION.SDK_INT >= 37 &&
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionRequest.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        } else {
            viewModel.connection.connect()
        }
    }
}
