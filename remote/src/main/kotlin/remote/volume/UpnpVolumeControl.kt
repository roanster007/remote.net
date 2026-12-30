package remote.volume

/**
 * Changes the volume of, and mutes, the UPnP renderer on this network. That is the TV itself and not a streaming stick
 * plugged into it, so its address differs from the stick's.
 */
class UpnpVolumeControl(private val find: () -> Renderer? = { RendererDiscovery.find() }) : VolumeControl {
    /** Kept between presses, because searching can take seconds. */
    private var renderer: Renderer? = null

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
        val target = renderer ?: find() ?: throw NoVolumeDeviceException()
        // Stays null if this fails, so that the next press searches again: the TV's address may have changed.
        renderer = null
        action(target)
        renderer = target
    }

    private companion object {
        val VOLUME_RANGE = 0..100
    }
}
