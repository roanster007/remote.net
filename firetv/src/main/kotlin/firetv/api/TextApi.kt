package firetv.api

import firetv.FireTvConnection
import firetv.KeyboardRequest
import kotlinx.serialization.json.Json

/** Text entry. Experimental: how the TV combines it with text already typed is not documented. */
public class TextApi internal constructor(private val connection: FireTvConnection) {
    public fun send(text: String): Unit =
        connection.command("/v1/FireTV/keyboard", Json.encodeToString(KeyboardRequest(text)))
}
