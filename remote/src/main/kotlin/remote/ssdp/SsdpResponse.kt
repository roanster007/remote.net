package remote.ssdp

import java.io.IOException
import java.net.URI
import remote.MacAddress
import remote.http

/** One device's answer to a search, sent from [ip]. */
class SsdpResponse private constructor(val ip: String, private val headers: Map<String, String>) {
    /** Which service the device answers for. */
    val service: String? get() = headers["ST"]

    /** Where the device describes itself. */
    val location: String? get() = headers["LOCATION"]

    val server: String? get() = headers["SERVER"]

    /**
     * Only DIAL answers can contain this, and only from devices that support being woken over the network.
     * It is the only way to learn it, as Android does not let apps look it up.
     */
    val mac: MacAddress?
        get() = headers["WAKEUP"]?.let { MAC.find(it) }?.let { MacAddress.parse(it.groupValues[1]) }

    /** Downloads the XML at [location]. Blocks. */
    @Throws(IOException::class)
    fun fetchDescription(): String {
        val uri = try {
            URI.create(location ?: throw IOException("$ip sent no LOCATION"))
        } catch (e: IllegalArgumentException) {
            throw IOException("Malformed LOCATION from $ip", e)
        }
        return http(uri)
    }

    override fun toString(): String = "$ip $headers"

    companion object {
        private val MAC = Regex("""MAC="?([0-9a-f:-]+)""", RegexOption.IGNORE_CASE)

        fun parse(ip: String, text: String): SsdpResponse {
            // Only the first colon ends the name: values such as addresses contain more.
            val headers = text.lines().filter { it.indexOf(':') > 0 }
                .associate { it.substringBefore(':').trim().uppercase() to it.substringAfter(':').trim() }
            return SsdpResponse(ip, headers)
        }
    }
}
