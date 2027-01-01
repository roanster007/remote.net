package firetv.token

/**
 * Keeps the client token of the one TV this version supports. Calls may block.
 *
 * The app decides where tokens are kept, so this module stays free of Android. Tokens give control of the
 * TV, so implementations must keep them private to the app.
 */
public interface TokenStore {
    /** Returns the token, or null if there is none. */
    public fun get(): String?

    /** Saves the token, replacing any existing one. */
    public fun save(token: String)

    /** Removes the token, if there is one. The next connection then has to pair. */
    public fun clear()
}
