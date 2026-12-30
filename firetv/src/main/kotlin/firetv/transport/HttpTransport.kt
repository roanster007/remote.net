package firetv.transport

import firetv.FireTvUnreachableException
import java.io.IOException

/** A POST request. Every Fire TV call is a POST. Not a data class, so logs cannot leak the token. */
public class HttpRequest(
    public val url: String,
    public val headers: Map<String, String>,
    /** JSON text, or null to send no body. */
    public val json: String?,
    /** Whether the connection may be shared with other such requests that closely follow each other. */
    public val keepAlive: Boolean = false,
)

public class HttpResponse(public val status: Int, public val body: String)

/** Sends requests to the TV. Replace it to use another HTTP library, or to fake the TV in tests. */
public fun interface HttpTransport {
    /**
     * Sends [request] at most once and returns the response, whatever its status.
     *
     * @throws FireTvUnreachableException if no connection was made, so the TV cannot have acted on it
     * @throws IOException if the connection failed later, when the TV may already have acted on it
     */
    @Throws(IOException::class)
    public fun post(request: HttpRequest): HttpResponse
}
