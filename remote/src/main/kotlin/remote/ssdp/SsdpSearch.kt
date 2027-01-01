package remote.ssdp

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/** Service types to search for. */
object SsdpService {
    /** Devices that can open apps, such as a Fire TV or a smart TV. */
    const val DIAL = "urn:dial-multiscreen-org:service:dial:1"

    /** Devices that play media, and have a volume. */
    const val MEDIA_RENDERER = "urn:schemas-upnp-org:device:MediaRenderer:1"
}

/** Asks all devices on the local network, over SSDP, whether they offer a service. Calls block. */
class SsdpSearch(
    private val timeoutMs: Int = DEFAULT_TIMEOUT_MS,
    private val target: InetSocketAddress = InetSocketAddress("239.255.255.250", 1900),
) {
    init {
        require(timeoutMs > 0) { "timeout must be positive" }
    }

    /**
     * Searches for all [services] at once, and passes each answer to [pick] until that returns a result. Returns
     * null if it never does in time. Devices may answer more than once.
     *
     * @throws IOException if the search could not be sent, for example with no network
     */
    fun <T : Any> find(vararg services: String, pick: (SsdpResponse) -> T?): T? {
        DatagramSocket().use { socket ->
            // UDP over WiFi drops packets, so ask twice.
            repeat(2) {
                for (service in services) {
                    val request = request(service).toByteArray()
                    socket.send(DatagramPacket(request, request.size, target))
                }
            }

            // One overall deadline: a per-packet timeout never ends on a network that keeps talking.
            val deadline = System.nanoTime() + timeoutMs * 1_000_000L
            while (true) {
                val response = receive(socket, deadline) ?: break
                pick(response)?.let { return it }
            }
        }
        return null
    }

    private fun receive(socket: DatagramSocket, deadline: Long): SsdpResponse? {
        val remainingMs = (deadline - System.nanoTime()) / 1_000_000L
        // Zero would mean waiting forever.
        if (remainingMs <= 0) return null
        // Each call to receive() starts its own timeout, so it only gets what is left.
        socket.soTimeout = remainingMs.toInt()
        val packet = DatagramPacket(ByteArray(4096), 4096)
        return try {
            socket.receive(packet)
            SsdpResponse.parse(packet.address.hostAddress, String(packet.data, 0, packet.length))
        } catch (_: SocketTimeoutException) {
            null
        }
    }

    private fun request(service: String) = "M-SEARCH * HTTP/1.1\r\n" +
        "HOST: 239.255.255.250:1900\r\n" +
        "MAN: \"ssdp:discover\"\r\n" +
        "MX: 2\r\n" +
        "ST: $service\r\n" +
        "\r\n"

    companion object {
        const val DEFAULT_TIMEOUT_MS = 3_000
    }
}
