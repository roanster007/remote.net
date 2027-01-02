package remote

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI

private const val CONNECT_TIMEOUT_MS = 2_000
private const val READ_TIMEOUT_MS = 3_000
private const val MAX_REPLY_BYTES = 64 * 1024

/**
 * Sends a GET, or a POST if there is a [body], and returns the reply. Any status but 200 is an error.
 *
 * After a success the connection stays open, and the platform uses it for the next request to the same address. Small
 * devices such as TVs cope badly with many new connections.
 */
internal fun http(uri: URI, headers: Map<String, String> = emptyMap(), body: String? = null): String {
    // The address comes from the network, and UPnP only uses plain HTTP.
    if (uri.scheme != "http") throw IOException("Not an HTTP address: $uri")
    // The TV is on the LAN, so a system proxy could not reach it.
    val connection = uri.toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
    try {
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = false
        headers.forEach(connection::setRequestProperty)
        if (body != null) {
            val bytes = body.toByteArray()
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
        }
        val status = connection.responseCode
        if (status != 200) throw IOException("HTTP $status from ${uri.authority}")
        return connection.inputStream.use { readLimited(it).decodeToString() }
    } catch (e: IOException) {
        connection.disconnect()
        throw e
    }
}

/** Stops reading at about [MAX_REPLY_BYTES], as any device on the network can answer a search. */
private fun readLimited(input: InputStream): ByteArray {
    val reply = ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (reply.size() < MAX_REPLY_BYTES) {
        val count = input.read(buffer)
        if (count == -1) break
        reply.write(buffer, 0, count)
    }
    return reply.toByteArray()
}
