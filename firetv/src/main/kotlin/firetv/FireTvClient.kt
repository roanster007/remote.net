package firetv

import firetv.api.AppsApi
import firetv.api.MediaApi
import firetv.api.PairingApi
import firetv.api.RemoteApi
import firetv.api.TextApi
import firetv.transport.HttpTransport
import firetv.transport.UrlConnectionTransport

/**
 * Client for the Fire TV API in openapi.yaml, with one property per group of operations.
 * Voice is out of scope for this version.
 *
 * Calls block, so on Android make them off the main thread. They throw [FireTvUnreachableException] or
 * [FireTvRejectedException] (a [FireTvInvalidTokenException] if pairing is needed again), or another [java.io.IOException] if the connection drops midway. If the
 * TV's remote service is asleep, calls wake it and try again.
 *
 * @param host the TV's address, for example from [FireTvDiscovery]
 * @param clientToken the token from [PairingApi.verifyPin], or null before pairing
 */
public class FireTvClient internal constructor(
    private val host: String,
    clientToken: String?,
    private val transport: HttpTransport,
    private val sleep: (Long) -> Unit,
) {
    @JvmOverloads
    public constructor(
        host: String,
        clientToken: String? = null,
        transport: HttpTransport = UrlConnectionTransport(),
    ) : this(host, clientToken, transport, Thread::sleep)

    init {
        // The host becomes part of a URL, so do not let it change the port or path.
        require(HOST.matches(host)) { "Not a host name or IPv4 address: $host" }
    }

    private val connection = FireTvConnection(host, clientToken, transport, sleep)

    public val pairing: PairingApi = PairingApi(connection)
    public val remote: RemoteApi = RemoteApi(connection)
    public val media: MediaApi = MediaApi(connection)
    public val apps: AppsApi = AppsApi(connection)
    public val text: TextApi = TextApi(connection)

    /** Starts the TV's remote service. Other calls do this themselves when they need to. */
    public fun wake(): Unit = connection.wake()

    /** Returns a client for the same TV that can send commands. */
    public fun withToken(clientToken: String): FireTvClient = FireTvClient(host, clientToken, transport, sleep)

    private companion object {
        val HOST = Regex("[A-Za-z0-9.-]+")
    }
}
