package remote.volume

import java.io.IOException

/** Changes the volume of the TV and mutes it, whatever its brand. */
interface VolumeControl {
    /**
     * Raises the volume by [steps], or lowers it if negative. Blocks.
     *
     * @throws NoVolumeDeviceException if there is no volume device on this network
     * @throws IOException if the device could not be reached or refused
     */
    @Throws(IOException::class)
    fun change(steps: Int)

    /** Mutes the TV, or unmutes it if it is muted. Blocks, and throws the same errors as [change]. */
    @Throws(IOException::class)
    fun toggleMute()
}

/** Nothing on this network offers volume control. */
class NoVolumeDeviceException : IOException("No volume device found on this network")
