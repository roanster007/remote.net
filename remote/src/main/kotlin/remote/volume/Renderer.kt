package remote.volume

import java.io.IOException
import java.net.URI

/** The RenderingControl service of a UPnP renderer. Calls block, and throw [IOException] on any failure. */
class Renderer internal constructor(private val controlUrl: URI) {
    fun volume(): Int {
        val response = call("GetVolume")
        return CURRENT_VOLUME.find(response)?.groupValues?.get(1)?.toIntOrNull()
            ?: throw IOException("No volume in the reply from ${controlUrl.authority}")
    }

    fun setVolume(volume: Int) {
        call("SetVolume", "<DesiredVolume>$volume</DesiredVolume>")
    }

    private fun call(action: String, arguments: String = ""): String = http(
        controlUrl,
        headers = mapOf(
            "Content-Type" to "text/xml; charset=\"utf-8\"",
            // The quotes are part of the value.
            "SOAPACTION" to "\"$SERVICE#$action\"",
        ),
        body = """<?xml version="1.0" encoding="utf-8"?>""" +
            """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" """ +
            """s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""" +
            """<u:$action xmlns:u="$SERVICE"><InstanceID>0</InstanceID><Channel>Master</Channel>$arguments</u:$action>""" +
            "</s:Body></s:Envelope>",
    )

    private companion object {
        const val SERVICE = "urn:schemas-upnp-org:service:RenderingControl:1"
        val CURRENT_VOLUME = Regex("""<CurrentVolume[^>]*>\s*(\d+)\s*</CurrentVolume>""")
    }
}
