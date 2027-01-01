package net.remote.app.connection

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import firetv.FireTvClient
import firetv.FireTvDiscovery
import kotlinx.coroutines.Dispatchers
import net.remote.app.data.RemoteDatabase
import net.remote.app.data.SqliteDeviceStore
import net.remote.app.data.SqliteTokenStore
import remote.volume.UpnpVolumeControl

/** Keeps the connection while the app is open, including when the screen rotates. */
class ConnectionViewModel(application: Application) : AndroidViewModel(application) {
    private val database = RemoteDatabase(application)
    private val devices = SqliteDeviceStore(database)

    val connection = TvConnection(
        scope = viewModelScope,
        io = Dispatchers.IO,
        store = SqliteTokenStore(database),
        devices = devices,
        volume = UpnpVolumeControl(tvMac = { devices.get()?.tv }),
        findTv = { mac ->
            FireTvDiscovery.discover(mac)
                // Without a MAC address there may be several, so prefer one that is confirmed to be made by Amazon.
                .maxByOrNull { it.verified }
                ?.let { FireTvClient(it.ip) }
        },
    )

    private var started = false

    /**
     * Asks for the devices if that was never done. Returns true if the app should connect now, which is the
     * first time only, so that rotating the screen does not connect again.
     */
    suspend fun start(): Boolean {
        if (started) return false
        val ready = connection.askForDevicesIfNeeded()
        // Only now, so that a screen rotated in the meantime starts again.
        started = true
        return ready
    }
}
