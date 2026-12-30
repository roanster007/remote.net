package net.remote.app.connection

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import firetv.FireTvClient
import firetv.FireTvDiscovery
import kotlinx.coroutines.Dispatchers
import net.remote.app.data.SqliteTokenStore
import remote.volume.UpnpVolumeControl

/** Keeps the connection while the app is open, including when the screen rotates. */
class ConnectionViewModel(application: Application) : AndroidViewModel(application) {
    val connection = TvConnection(
        scope = viewModelScope,
        io = Dispatchers.IO,
        store = SqliteTokenStore(application),
        volume = UpnpVolumeControl(),
        findTv = {
            // This version supports one TV, so prefer one that is confirmed to be made by Amazon.
            FireTvDiscovery.discover(FireTvDiscovery.DEFAULT_TIMEOUT_MS)
                .maxByOrNull { it.verified }
                ?.let { FireTvClient(it.ip) }
        },
    )

    private var started = false

    /** Runs [connect] the first time only, so that rotating the screen does not connect again. */
    fun startOnce(connect: () -> Unit) {
        if (!started) {
            started = true
            connect()
        }
    }
}
