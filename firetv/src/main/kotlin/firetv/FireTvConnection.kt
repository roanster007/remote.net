package firetv

import firetv.transport.HttpRequest
import firetv.transport.HttpResponse
import firetv.transport.HttpTransport

/** Addressing, headers, error handling and wake-up, shared by every API group. */
internal class FireTvConnection(
    private val host: String,
    private val clientToken: String?,
    private val transport: HttpTransport,
    private val sleep: (Long) -> Unit,
) {
    fun wake() {
        val response = transport.post(
            HttpRequest("http://$host:$WAKE_PORT/apps/FireTVRemote", mapOf(USER_AGENT), json = null),
        )
        if (response.status !in 200..299) throw rejected(response)
    }

    /** Sends a command that needs pairing and answers "OK". */
    fun command(path: String, json: String? = null, keepAlive: Boolean = true) {
        val token = checkNotNull(clientToken) { "Pair with the Fire TV first" }
        expectOk(send(path, json, mapOf("X-Client-Token" to token), keepAlive))
    }

    /**
     * Sends a request that works before pairing. It does not share a connection: the user takes longer to
     * type a PIN than the TV keeps one open.
     */
    fun unpaired(path: String, json: String): HttpResponse = send(path, json, emptyMap(), keepAlive = false)

    fun expectOk(response: HttpResponse) {
        if (readDescription(response.body) != "OK") throw rejected(response)
    }

    fun rejected(response: HttpResponse): FireTvRejectedException {
        val description = readDescription(response.body)
        // A wrong API key is also a 403, and pairing again would not fix that. Only the text differs.
        val invalidToken = response.status == 403 &&
            description.orEmpty().contains("invalid client token", ignoreCase = true)
        return if (invalidToken) {
            FireTvInvalidTokenException(response.status, description)
        } else {
            FireTvRejectedException(response.status, description)
        }
    }

    private fun send(
        path: String,
        json: String?,
        extraHeaders: Map<String, String>,
        keepAlive: Boolean,
    ): HttpResponse {
        val headers = mapOf("X-Api-Key" to API_KEY, USER_AGENT) + extraHeaders
        val response = postWakingIfNeeded(HttpRequest("https://$host:$API_PORT$path", headers, json, keepAlive))
        if (response.status !in 200..299) throw rejected(response)
        return response
    }

    /**
     * The TV stops listening when idle. Only a failure to connect is retried: after any other failure
     * the TV may already have acted, and repeating a key press is worse than losing one.
     */
    private fun postWakingIfNeeded(request: HttpRequest): HttpResponse {
        try {
            return transport.post(request)
        } catch (_: FireTvUnreachableException) {
            wake()
        }
        // How long the service takes to start is unknown, so probe quickly and then back off.
        for (delay in RETRY_DELAYS_MS) {
            sleep(delay)
            try {
                return transport.post(request)
            } catch (_: FireTvUnreachableException) {
                // Still starting.
            }
        }
        throw FireTvUnreachableException("$host woke up but its remote service did not start")
    }

    internal companion object {
        const val API_PORT = 8080
        const val WAKE_PORT = 8009
        /** The same fixed value for every client. It identifies the API and is not a secret. */
        const val API_KEY = "0987654321"
        val USER_AGENT = "User-Agent" to "okhttp/4.10.0"
        val RETRY_DELAYS_MS = listOf(250L, 500L, 1_000L, 2_000L)
    }
}
