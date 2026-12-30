package firetv

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// The JSON bodies from openapi.yaml. Property names are the names sent to the TV.

@Serializable
internal class PinDisplayRequest(val friendlyName: String)

@Serializable
internal class PinVerifyRequest(val pin: String)

@Serializable
internal class MediaScanRequest(val direction: String, val keyAction: KeyAction)

@Serializable
internal class KeyAction(val keyActionType: String)

@Serializable
internal class KeyboardRequest(val text: String)

/** Every response has this shape. For pin/verify, [description] is the client token. */
@Serializable
internal class StatusResponse(val description: String? = null)

private val lenientJson = Json { ignoreUnknownKeys = true }

/** Returns the response's description, or null if there is none or [body] is not the expected JSON. */
internal fun readDescription(body: String): String? = try {
    lenientJson.decodeFromString<StatusResponse>(body).description
} catch (_: SerializationException) {
    // An unreadable reply is reported as a rejection with its HTTP status, not as a parsing error.
    null
}
