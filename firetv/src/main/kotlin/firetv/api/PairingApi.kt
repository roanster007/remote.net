package firetv.api

import firetv.FireTvConnection
import firetv.FireTvWrongPinException
import firetv.PinDisplayRequest
import firetv.PinVerifyRequest
import firetv.readDescription
import kotlinx.serialization.json.Json

/** Pairs with the TV to obtain a client token. */
public class PairingApi internal constructor(private val connection: FireTvConnection) {

    /** Shows a PIN on the TV, for the user to read and type in. [friendlyName] identifies this client. */
    public fun displayPin(friendlyName: String) {
        require(friendlyName.isNotBlank()) { "friendlyName must not be blank" }
        connection.expectOk(
            connection.unpaired("/v1/FireTV/pin/display", Json.encodeToString(PinDisplayRequest(friendlyName))),
        )
    }

    /**
     * Exchanges the [pin] shown on the TV for a client token. Store the token and keep it secret.
     *
     * @throws FireTvWrongPinException if the PIN does not match
     */
    public fun verifyPin(pin: String): String {
        require(PIN.matches(pin)) { "The PIN must be four digits" }
        val response = connection.unpaired("/v1/FireTV/pin/verify", Json.encodeToString(PinVerifyRequest(pin)))
        // A missing description is an unreadable reply, which says nothing about the PIN.
        val token = readDescription(response.body) ?: throw connection.rejected(response)
        // The TV reports a wrong PIN as a success with an empty token.
        if (token.isBlank()) throw FireTvWrongPinException(response.status)
        return token
    }

    private companion object {
        val PIN = Regex("[0-9]{4}")
    }
}
