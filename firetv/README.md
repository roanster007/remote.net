# firetv

Kotlin client for the Fire TV local API described in [openapi.yaml](openapi.yaml), plus network
discovery ([discovery.md](discovery.md)). It knows nothing about the remote.net app, so other JVM
and Android apps can use it. Its only library dependency is kotlinx.serialization, for JSON.

```kotlin
val ip = FireTvDiscovery.discover(3000).first().ip
val tv = FireTvClient(ip)
tv.pairing.displayPin("My remote")
val token = tv.pairing.verifyPin(pinTypedByTheUser)   // store this and keep it secret

val paired = tv.withToken(token)                      // or FireTvClient(ip, token) next time
paired.remote.press(RemoteAction.HOME)
paired.apps.launch("com.netflix.ninja")
```

| Package | Contents |
|---|---|
| `firetv` | `FireTvClient`, its exceptions, `FireTvDiscovery` |
| `firetv.api` | One class per API group: pairing, remote, media, apps, text |
| `firetv.token` | `TokenManager` to get or replace the TV's token, and the `TokenStore` your app implements |
| `firetv.transport` | `HttpTransport`, and the default built on `HttpURLConnection` |

To keep tokens between runs, implement `TokenStore` and use `TokenManager`. The remote.net app's
implementation is `SqliteTokenStore` in `app/`.

```kotlin
val tokens = TokenManager(FireTvClient(ip), store)
tokens.getToken()                      // null if not paired yet
tokens.requestNewToken("My remote")    // shows a PIN on the TV
tokens.submitPin(pinTypedByTheUser)    // stores the new token in place of the old one
```

## Current limits

- **One TV only.** This version stores a single token, so pairing with another TV replaces the first one's
  token. Discovery can return several TVs, but the app should use just one. To support more, store a token
  per TV, keyed by the permanent `uuid:` in the TV's discovery reply and not by its IP address, which can
  change.
- **No voice control.** Voice is out of scope for this version. The TV has a call to start and stop
  listening (`/v1/FireTV/voiceCommand` in `openapi.yaml`), but how to send it the audio is not known.

## Behaviour to know about

- **Calls block.** On Android, run them off the main thread.
- **Waking is automatic.** If the TV refuses the connection, the client wakes it and retries for up to
  about 4 seconds of pauses, plus connection timeouts. It never repeats a command that the TV may
  already have received.
- **Errors:** `FireTvUnreachableException` (never connected), `FireTvRejectedException` (the TV said no),
  or another `IOException` (the connection dropped midway). `FireTvInvalidTokenException` is the kind of
  rejection that means the token no longer works: discard it and pair again. `FireTvWrongPinException`
  means the user should retype the PIN.
- **The TV is not authenticated.** Its certificate does not verify, so the client accepts any. Someone on
  the same network could pose as the TV and capture the token.
- **On Android,** the app needs the `INTERNET` permission, and must allow plain HTTP for the wake call.
  From Android 17 it must also ask the user for `ACCESS_LOCAL_NETWORK`.
