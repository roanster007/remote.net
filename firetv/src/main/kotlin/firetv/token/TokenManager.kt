package firetv.token

import firetv.FireTvClient
import firetv.FireTvWrongPinException

/**
 * Gets, requests and replaces the TV's client token. This version supports one TV.
 *
 * A new token takes two steps, because the user has to read a PIN from the TV in between:
 * [requestNewToken], then [submitPin]. Calls block, and throw the same errors as [FireTvClient].
 */
public class TokenManager(
    private val client: FireTvClient,
    private val store: TokenStore,
) {
    /** Returns the stored token, or null if the TV has not been paired. The TV may have revoked it. */
    public fun getToken(): String? = store.get()

    /** Shows a PIN on the TV. The existing token stays in place until [submitPin] succeeds. */
    public fun requestNewToken(friendlyName: String): Unit = client.pairing.displayPin(friendlyName)

    /**
     * Exchanges the PIN for a new token, stores it in place of the old one, and returns it.
     *
     * @throws FireTvWrongPinException if the PIN does not match; the existing token is kept
     */
    public fun submitPin(pin: String): String {
        val token = client.pairing.verifyPin(pin)
        store.save(token)
        return token
    }
}
