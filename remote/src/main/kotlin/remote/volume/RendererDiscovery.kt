package remote.volume

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URI

/**
 * Finds a UPnP renderer on the local network over SSDP. Blocks.
 *
 * FireTvDiscovery has a similar search, but it must stay a single file that runs from a terminal.
 */
object RendererDiscovery {
    private const val TIMEOUT_MS = 3_000
    private val SSDP = InetSocketAddress("239.255.255.250", 1900)

    private const val SEARCH = "M-SEARCH * HTTP/1.1\r\n" +
        "HOST: 239.255.255.250:1900\r\n" +
        "MAN: \"ssdp:discover\"\r\n" +
        "MX: 2\r\n" +
        "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n" +
        "\r\n"

    private val LOCATION = Regex("""^LOCATION:\s*(\S+)""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

    // A few flat text fields don't justify an XML parser, whose safe settings differ on Android.
    private val SERVICE = Regex("""<service>.*?</service>""", RegexOption.DOT_MATCHES_ALL)
    private val CONTROL_URL = Regex("""<controlURL>\s*([^<\s]+)\s*</controlURL>""")

    /**
     * Returns the first renderer that answers and has a volume, or null if none does in time.
     *
     * @throws IOException if the search could not be sent, for example with no network
     */
    fun find(): Renderer? = find(SSDP, TIMEOUT_MS)

    internal fun find(target: InetSocketAddress, timeoutMs: Int): Renderer? {
        DatagramSocket().use { socket ->
            val search = SEARCH.toByteArray()
            // UDP over WiFi drops packets, so ask twice.
            repeat(2) { socket.send(DatagramPacket(search, search.size, target)) }

            // One overall deadline: a per-packet timeout never ends on a network that keeps talking.
            val deadline = System.nanoTime() + timeoutMs * 1_000_000L
            val tried = mutableSetOf<String>()
            while (true) {
                val response = receive(socket, deadline) ?: break
                val location = LOCATION.find(response)?.groupValues?.get(1) ?: continue
                if (tried.add(location)) rendererAt(location)?.let { return it }
            }
        }
        return null
    }

    private fun receive(socket: DatagramSocket, deadline: Long): String? {
        val remainingMs = (deadline - System.nanoTime()) / 1_000_000L
        // Zero would mean waiting forever.
        if (remainingMs <= 0) return null
        socket.soTimeout = remainingMs.toInt()
        val packet = DatagramPacket(ByteArray(4096), 4096)
        return try {
            socket.receive(packet)
            String(packet.data, 0, packet.length)
        } catch (_: SocketTimeoutException) {
            null
        }
    }

    /** Returns null for a device that cannot be used, so that the search goes on to the next one. */
    private fun rendererAt(location: String): Renderer? = try {
        val description = URI.create(location)
        SERVICE.findAll(http(description))
            .map { it.value }
            .firstOrNull { "urn:schemas-upnp-org:service:RenderingControl:" in it }
            ?.let { CONTROL_URL.find(it) }
            // The control URL may be relative to the description's own address.
            ?.let { Renderer(description.resolve(it.groupValues[1])) }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        // Malformed address.
        null
    }
}
