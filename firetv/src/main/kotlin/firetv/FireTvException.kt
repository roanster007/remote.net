package firetv

import java.io.IOException

/** The TV could not be reached, or refused the request. */
public sealed class FireTvException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** No connection could be made, so the TV did not receive the request. */
public class FireTvUnreachableException(message: String, cause: Throwable? = null) :
    FireTvException(message, cause)

/** The TV answered, but did not accept the request. */
public open class FireTvRejectedException(public val status: Int, public val description: String?) :
    FireTvException("Fire TV rejected the request (HTTP $status): ${description ?: "no description"}")

/** The TV does not accept the client token, for example after a reset. Discard it and pair again. */
public class FireTvInvalidTokenException(status: Int, description: String?) :
    FireTvRejectedException(status, description)

/** The PIN does not match the one on the TV. Ask the user for it again. */
public class FireTvWrongPinException(status: Int) : FireTvRejectedException(status, "")
