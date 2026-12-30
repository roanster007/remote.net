package remote.volume

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI

/** A TV on loopback that answers like the Sony TV this was built for, including its relative control URL. */
internal class FakeRenderer(var volume: Int = 7, controlService: String = "RenderingControl") : AutoCloseable {
    val actions = mutableListOf<String>()
    var status = 200
    var failSet = false
    var volumeReply: (Int) -> String = { "<CurrentVolume>$it</CurrentVolume>" }

    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private val base = "http://127.0.0.1:${server.address.port}"
    val location = "$base/dmr.xml"
    val renderer = Renderer(URI("$base/control/RenderingControl"))

    init {
        fun service(name: String) = "<service>\n<serviceType>urn:schemas-upnp-org:service:$name:1</serviceType>\n" +
            "<controlURL>control/$name</controlURL>\n</service>\n"
        reply("/dmr.xml") { "<serviceList>${service("AVTransport")}${service(controlService)}</serviceList>" }
        reply("/control/RenderingControl") { (soapAction, body) ->
            val action = soapAction.removeSurrounding("\"").substringAfter("RenderingControl:1#")
            actions += action
            if (action == "SetVolume" && status == 200 && !failSet) {
                volume = Regex("<DesiredVolume>(\\d+)<").find(body)!!.groupValues[1].toInt()
            }
            volumeReply(volume)
        }
        server.start()
    }

    private fun reply(path: String, answer: (Pair<String, String>) -> String) {
        server.createContext(path) { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            val reply = answer(exchange.requestHeaders.getFirst("SOAPACTION").orEmpty() to body).toByteArray()
            val setting = "#SetVolume" in exchange.requestHeaders.getFirst("SOAPACTION").orEmpty()
            exchange.sendResponseHeaders(if (failSet && setting) 500 else status, reply.size.toLong())
            exchange.responseBody.use { it.write(reply) }
        }
    }

    override fun close() = server.stop(0)
}
