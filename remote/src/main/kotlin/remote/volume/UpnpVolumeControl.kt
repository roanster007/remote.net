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
    // Wall-clock time, because System.nanoTime() stands still while an Android phone sleeps.
    private val now: () -> Long = System::currentTimeMillis,
    private val find: (MacAddress?) -> Renderer? = RendererDiscovery::find,
) : VolumeControl {
    /** Kept between presses, because searching can take seconds. */
    private var renderer: Renderer? = null

    /** What [renderer] was searched for with. If the user has changed it since, that is the wrong TV. */
    private var rendererMac: MacAddress? = null

    /** What [renderer] last reported or was set to, and when. */
    private var lastVolume = 0
    private var lastVolumeAt: Long? = null

    // Synchronized, because two overlapping changes would read the same volume and one would be lost.
    @Synchronized
    override fun change(steps: Int) = withRenderer {
        val current = recentVolume() ?: it.volume().also(::remember)
        val wanted = (current + steps).coerceIn(VOLUME_RANGE)
        if (wanted != current) {
            it.setVolume(wanted)
            remember(wanted)
        }
    }

    /**
     * Saves asking the TV on each of several quick presses. Returns null if it must be asked, because its own remote
     * can change the volume too.
     */
    private fun recentVolume(): Int? = lastVolume.takeIf {
        // A negative time means that the clock was changed, so the real age is unknown.
        lastVolumeAt?.let { now() - it in 0 until REMEMBER_MS } == true
    }

    private fun remember(volume: Int) {
        lastVolume = volume
        lastVolumeAt = now()
    }

    // Asks the TV first, because its own remote can also mute it.
    @Synchronized
    override fun toggleMute() = withRenderer { it.setMuted(!it.isMuted()) }

    private fun withRenderer(action: (Renderer) -> Unit) {
        val mac = tvMac()
        val target = renderer?.takeIf { rendererMac == mac } ?: search(mac)
        // Stays null if this fails, so that the next press searches again: the TV's address may have changed.
        renderer = null
        action(target)
        renderer = target
        rendererMac = mac
    }

    private fun search(mac: MacAddress?): Renderer {
        // This may be another TV, or the last change may have failed halfway.
        lastVolumeAt = null
        return find(mac) ?: throw NoVolumeDeviceException()
    }

    private companion object {
        const val REMEMBER_MS = 2_000L
        val VOLUME_RANGE = 0..100
    }
}
