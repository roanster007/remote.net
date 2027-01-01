package remote.volume

import java.io.IOException
import java.net.URI
import remote.MacAddress
import remote.ssdp.SsdpResponse
import remote.ssdp.SsdpSearch
import remote.ssdp.SsdpService

/** Finds a UPnP renderer on the local network. Blocks. */
object RendererDiscovery {
    // A few flat text fields don't justify an XML parser, whose safe settings differ on Android.
    private val SERVICE = Regex("""<service>.*?</service>""", RegexOption.DOT_MATCHES_ALL)
    private val CONTROL_URL = Regex("""<controlURL>\s*([^<\s]+)\s*</controlURL>""")

    /**
     * Returns the renderer with this [mac] address, or the first that answers if it is null. It must have a volume.
     * Returns null if there is none in time.
     *
     * @throws IOException if the search could not be sent, for example with no network
     */
    fun find(mac: MacAddress?): Renderer? = find(mac, SsdpSearch())

    internal fun find(mac: MacAddress?, search: SsdpSearch): Renderer? {
        val candidates = RendererCandidates(mac)
        // Only a DIAL answer can contain the MAC address.
        val services = listOfNotNull(SsdpService.MEDIA_RENDERER, SsdpService.DIAL.takeIf { mac != null })
        return search.find(*services.toTypedArray()) { response ->
            candidates.add(response).firstNotNullOfOrNull(::rendererAt)
        }
    }

    /** Returns null for a device that cannot be used, so that the search goes on to the next one. */
    private fun rendererAt(response: SsdpResponse): Renderer? = try {
        SERVICE.findAll(response.fetchDescription())
            .map { it.value }
            .firstOrNull { "urn:schemas-upnp-org:service:RenderingControl:" in it }
            ?.let { CONTROL_URL.find(it) }
            // The control URL may be relative to the description's own address.
            ?.let { Renderer(URI.create(response.location).resolve(it.groupValues[1])) }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        // Malformed control URL.
        null
    }
}
