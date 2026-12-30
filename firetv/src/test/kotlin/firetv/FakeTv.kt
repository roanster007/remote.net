package firetv

import firetv.transport.HttpRequest
import firetv.transport.HttpResponse
import firetv.transport.HttpTransport
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

/** Stands in for the TV: records requests and plays back queued results, then answers "OK". */
class FakeTv : HttpTransport {
    val requests = mutableListOf<HttpRequest>()
    val sleeps = mutableListOf<Long>()
    private val results = ArrayDeque<() -> HttpResponse>()

    val paired = FireTvClient("192.168.1.40", "TOKEN", this, sleeps::add)
    val unpaired = FireTvClient("192.168.1.40", null, this, sleeps::add)

    fun replies(status: Int, body: String) = apply { results += { HttpResponse(status, body) } }

    fun fails(error: IOException) = apply { results += { throw error } }

    fun refusesConnection() = fails(FireTvUnreachableException("refused"))

    override fun post(request: HttpRequest): HttpResponse {
        requests += request
        return results.removeFirstOrNull()?.invoke() ?: HttpResponse(200, """{"description":"OK"}""")
    }

    /** Asserts that exactly one paired command was sent, to [path] on the control port. */
    fun assertCommand(path: String, json: String?, keepAlive: Boolean = true) {
        val request = requests.single()
        assertEquals("https://192.168.1.40:8080$path", request.url)
        assertEquals("0987654321", request.headers["X-Api-Key"])
        assertEquals("TOKEN", request.headers["X-Client-Token"])
        assertEquals(keepAlive, request.keepAlive)
        assertEquals("okhttp/4.10.0", request.headers["User-Agent"])
        if (json == null) assertNull(request.json) else assertEquals(json, request.json)
    }
}
