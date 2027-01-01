package firetv

import java.io.IOException
import java.net.URI
import remote.MacAddress
import remote.ssdp.SsdpResponse
import remote.ssdp.SsdpSearch
import remote.ssdp.SsdpService

/** Finds Fire TVs on the local network. The rules are described in discovery.md. Calls block. */
public object FireTvDiscovery {
    /** A discovered Fire TV. */
    public class Device internal constructor(
        public val ip: String,
        /** Name set by the owner, or null if the device description could not be read. */
        public val name: String?,
        /** True if the device description named Amazon as the manufacturer. */
        public val verified: Boolean,
    )

    /** Android uses this range on any WiFi Direct network it hosts. Devices on the home WiFi cannot reach it. */
    private const val WIFI_DIRECT_PREFIX = "192.168.49."

    private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

    /**
     * With a [mac] address, returns the device that has it, as soon as it answers. The address is trusted to be
     * that of a Fire TV. Without one, searches for the whole time and returns every device that looks like a Fire TV.
     *
     * @return an empty list if none answered
     * @throws IOException if the search could not be sent, for example with no network
     */
    @Throws(IOException::class)
    public fun discover(mac: MacAddress?): List<Device> = discover(mac, SsdpSearch()) {}

    internal fun discover(mac: MacAddress?, search: SsdpSearch, log: (String) -> Unit): List<Device> {
        // By address, because a Fire TV answers more than once.
        val matches = linkedMapOf<String, SsdpResponse>()
        search.find(SsdpService.DIAL) { response ->
            val wanted = if (mac == null) looksLikeFireTv(response) else response.mac == mac
            val ip = if (wanted) lanAddress(response) else null
            log((if (ip == null) "ignored " else "matched ") + response)
            if (ip != null) matches.putIfAbsent(ip, response)
            // Anything but null ends the search.
            ip.takeIf { mac != null }
        }
        return matches.mapNotNull { (ip, response) -> describe(ip, response, trusted = mac != null, log) }
    }

    /** Only for when the user gave no MAC address: other TVs answer the same search. */
    internal fun looksLikeFireTv(response: SsdpResponse): Boolean =
        // Any one sign is enough. Not every Fire TV sends its MAC address.
        response.mac?.let(AmazonDevices::include) == true ||
            "Cling/" in response.server.orEmpty() ||
            ":60000/upnp/dev/" in response.location.orEmpty()

    /**
     * Picks the address other devices can reach, or null if there is none. Fire TVs also answer from their WiFi
     * Direct interface (192.168.49.1), where LOCATION may still hold the LAN address.
     */
    internal fun lanAddress(response: SsdpResponse): String? {
        val host = try {
            response.location?.let { URI.create(it).host }
        } catch (_: IllegalArgumentException) {
            null
        }
        val ip = host?.takeIf(IPV4::matches) ?: response.ip
        return ip.takeUnless { it.startsWith(WIFI_DIRECT_PREFIX) }
    }

    /** Returns null if the description shows that this is not an Amazon device, unless it is [trusted] to be one. */
    private fun describe(ip: String, response: SsdpResponse, trusted: Boolean, log: (String) -> Unit): Device? {
        val xml = try {
            response.fetchDescription()
        } catch (e: IOException) {
            // The answer already matched, so an unreadable description only costs us the name.
            log("no description for $ip: $e")
            return Device(ip, name = null, verified = false)
        }
        val manufacturer = tag(xml, "manufacturer")
        val amazon = manufacturer?.contains("amazon", ignoreCase = true)
        // Cling is a general-purpose UPnP library, so other vendors' devices look like a Fire TV too.
        if (!trusted && amazon == false) {
            log("rejected $ip: made by $manufacturer")
            return null
        }
        return Device(ip, tag(xml, "friendlyName"), verified = amazon == true)
    }

    // Two flat text fields don't justify an XML parser, whose safe settings differ on Android.
    private fun tag(xml: String, name: String): String? =
        Regex("<$name>\\s*([^<]*?)\\s*</$name>").find(xml)?.groupValues?.get(1)?.ifEmpty { null }
            ?.replace("&lt;", "<")?.replace("&gt;", ">")?.replace("&quot;", "\"")
            ?.replace("&apos;", "'")?.replace("&#39;", "'")?.replace("&amp;", "&")
}
