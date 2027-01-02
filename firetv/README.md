# firetv

Kotlin client for the Fire TV local API described in [openapi.yaml](openapi.yaml), plus network
discovery ([discovery.md](discovery.md)). It knows nothing about the remote.net app, so other JVM
and Android apps can use it. Its only library dependency is kotlinx.serialization, for JSON.

```kotlin
val ip = FireTvDiscovery.discover(mac = null).first().ip   // or its MacAddress instead of null
val tv = FireTvClient(ip)
tv.pairing.displayPin("My remote")
val token = tv.pairing.verifyPin(pinTypedByTheUser)   // store this and keep it secret

val paired = tv.withToken(token)                      // or FireTvClient(ip, token) next time
paired.remote.press(RemoteAction.HOME)
paired.apps.launch("com.netflix.ninja")                // the package name of any app
```

| Package | Contents |
|---|---|
| `firetv` | `FireTvClient`, its exceptions, `FireTvDiscovery`, `AmazonDevices` to check a MAC address, and `press` for the brand-neutral buttons in `remote/` |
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
- **The first press after a pause is slower.** It opens a new connection. See below.

### Connection reuse

Opening a connection takes longer than sending a command, so button presses less than 3 seconds apart share one
(`UrlConnectionTransport`). After 3 idle seconds, or any connection failure, the next command opens a new one.

Measured on 2026-12-30 with rejected requests, from a Mac on WiFi to a Fire TV Stick on the same network:

| | Time per request |
|---|---|
| Ping | about 9 ms |
| New connection | 70-90 ms, 190 ms for the first |
| Reused connection | 23-46 ms |

- **Why 3 seconds:** the TV closes a connection after 5 idle seconds. A press sent on a closed connection is
  lost, since it is not sent again, so this leaves a margin.
- **Pairing, waking and sending text never share a connection.** Typing takes longer than the TV keeps one open.
- **Use one `FireTvClient` for all commands,** and avoid sending several at once. When five connections were
  opened to the TV together, two got no answer.
- **Not measured:** times from a phone, and for commands that the TV accepts. Do not measure this in the
  Android emulator: its network adds 500 ms to every new connection.

## Behaviour to know about

- **Calls block.** On Android, run them off the main thread.
- **Waking is automatic.** If the TV refuses the connection, the client wakes it and retries for up to
  about 4 seconds of pauses, plus connection timeouts. It never repeats a command that the TV may
  already have received, because a lost press is better than a double one.
- **Timeouts:** 2 seconds to connect and 3 seconds for the reply. After that the request is dropped.
- **Errors:** `FireTvUnreachableException` (never connected), `FireTvRejectedException` (the TV said no),
  or another `IOException` (the connection dropped midway). `FireTvInvalidTokenException` is the kind of
  rejection that means the token no longer works: discard it and pair again. `FireTvWrongPinException`
  means the user should retype the PIN.
- **The TV is not authenticated.** Its certificate does not verify, so the client accepts any. Someone on
  the same network could pose as the TV and capture the token.
- **On Android,** the app needs the `INTERNET` permission, and must allow plain HTTP for the wake call.
  From Android 17 it must also ask the user for `ACCESS_LOCAL_NETWORK`.
