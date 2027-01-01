package remote.volume

import remote.MacAddress
import remote.ssdp.SsdpResponse
import remote.ssdp.SsdpService

/**
 * Decides which answers to a search are worth trying.
 *
 * A renderer's own answer does not contain its MAC address, but a TV also answers searches for DIAL, and that
 * answer can. So with a [wanted] address, a renderer only counts once a DIAL answer from the same IP address has
 * shown that it is the right device.
 */
internal class RendererCandidates(private val wanted: MacAddress?) {
    private val waiting = mutableListOf<SsdpResponse>()
    private val seen = mutableSetOf<String>()
    private val wantedIps = mutableSetOf<String>()

    /** Takes one answer, and returns those that can be tried now. */
    fun add(response: SsdpResponse): List<SsdpResponse> {
        if (wanted != null && response.mac == wanted) wantedIps += response.ip
        val location = response.location
        if (location != null && response.service != SsdpService.DIAL && seen.add(location)) waiting += response

        val ready = waiting.filter { wanted == null || it.ip in wantedIps }
        waiting -= ready.toSet()
        return ready
    }
}
