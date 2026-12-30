package firetv.api

import firetv.FireTvConnection
import firetv.KeyAction
import firetv.MediaScanRequest
import kotlinx.serialization.json.Json

/** Playback control. */
public class MediaApi internal constructor(private val connection: FireTvConnection) {
    public fun playPause(): Unit = connection.command("/v1/media?action=play")

    public fun fastForward(): Unit = scan("forward")

    public fun rewind(): Unit = scan("back")

    private fun scan(direction: String) = connection.command(
        "/v1/media?action=scan",
        Json.encodeToString(MediaScanRequest(direction, KeyAction("keyDown"))),
    )
}
