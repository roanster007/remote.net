# Setup

## Requirements

- JDK 17 or later (tested on 25).
- Android SDK with platform 37.2. On macOS:

  ```sh
  brew install --cask android-commandlinetools
  SDK=/opt/homebrew/share/android-commandlinetools
  "$SDK/cmdline-tools/latest/bin/android" --sdk="$SDK" sdk install platforms/android-37.2 platform-tools
  echo "sdk.dir=$SDK" > local.properties
  ```

  `local.properties` is specific to your machine and is not committed.

Gradle needs no install; `./gradlew` downloads the right version.

## Modules

| Module | Contents | Depends on |
|---|---|---|
| `app/` | Android app: screens and wiring | `remote`, `firetv` |
| `remote/` | Brand-neutral remote logic, and volume over UPnP | nothing |
| `firetv/` | Fire TV API, pairing and discovery | `remote` |

`remote/` and `firetv/` are plain JVM modules, so they can be run and tested without a phone.

## Build and check

```sh
./gradlew assembleDebug lint test
```

The app is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Install on a phone

`adb` may also be connected to the Fire TV, and `./gradlew installDebug` installs on **every**
connected device. Pick the phone explicitly:

```sh
adb devices
adb -s PHONE_SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
```

## Fire TV discovery helper

Run from the repository root, on the same network as the Fire TV:

```sh
java firetv/src/main/java/firetv/FireTvDiscovery.java
```

It prints one line per Fire TV: IP address, a tab, then the name. Options:

- `--timeout MS`: how long to listen for answers (default 3000).
- `--verbose`: print every response, and why it was matched or ignored, to stderr.

Exit codes: `0` found, `1` none found, `2` bad usage or network error.

## Remote module tests

`./gradlew :remote:test` covers finding the TV and changing its volume. The tests use fakes on loopback and
need no TV.

## Fire TV module tests

`./gradlew :firetv:test` covers the API client and discovery. The tests use fakes on loopback and need
no Fire TV. The report is `firetv/build/reports/tests/test/index.html`. For how to use the client, see
`firetv/README.md`.
