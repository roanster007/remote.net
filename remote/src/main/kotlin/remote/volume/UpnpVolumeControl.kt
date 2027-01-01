package remote.volume

import remote.MacAddress

/**
 * Changes the volume of, and mutes, the UPnP renderer on this network. That is the TV itself and not a streaming stick
 * plugged into it, so its address differs from the stick's.
 *
 * [tvMac] is asked on each press which TV to use, and returns null for the first one found.
 */
class UpnpVolumeControl(
    private val tvMac: () -> MacAddress? = { null },
    private val find: (MacAddress?) -> Renderer? = RendererDiscovery::find,
) : VolumeControl {
    /** Kept between presses, because searching can take seconds. */
    private var renderer: Renderer? = null

    /** What [renderer] was searched for with. If the user has changed it since, that is the wrong TV. */
    private var rendererMac: MacAddress? = null

    // Synchronized, because two overlapping changes would read the same volume and one would be lost.
    @Synchronized
    override fun change(steps: Int) = withRenderer {
        val current = it.volume()
        val wanted = (current + steps).coerceIn(VOLUME_RANGE)
        if (wanted != current) it.setVolume(wanted)
    }

    // Asks the TV first, because its own remote can also mute it.
    @Synchronized
    override fun toggleMute() = withRenderer { it.setMuted(!it.isMuted()) }

    private fun withRenderer(action: (Renderer) -> Unit) {
        val mac = tvMac()
        val target = renderer?.takeIf { rendererMac == mac } ?: find(mac) ?: throw NoVolumeDeviceException()
        // Stays null if this fails, so that the next press searches again: the TV's address may have changed.
        renderer = null
        action(target)
        renderer = target
        rendererMac = mac
    }

    private companion object {
        val VOLUME_RANGE = 0..100
    }
}
