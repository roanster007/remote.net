<p align="center"><img src="assets/remote-logo.png" alt="remote.net logo" width="200"></p>

# remote.net

An Android app that turns your phone into a WiFi remote for a Fire TV, and for the volume of the TV it is
plugged into.

## Aim

Replace the remotes on the sofa with one app that:

- **covers both devices:** the Fire TV Stick for navigation and apps, and the TV itself for sound;
- **stays on your home network:** the app talks directly to the devices, with no account or cloud service;
- **does not depend on one brand:** Fire TV code is kept in its own module, apart from the general remote logic.

## Functionality

<p align="center"><img src="assets/remote-screen.png" alt="The remote: app tiles, sleep, volume, keyboard and mute buttons, a direction pad, and navigation and playback buttons" width="280"></p>

| Feature | What it does |
|---|---|
| Choosing devices | Asks for the MAC addresses of the Fire TV and the TV, so that it controls the right ones |
| Finding the TV | Finds the Fire TV on your WiFi and wakes it if it is asleep |
| Pairing | Asks once for the PIN shown on the TV, then remembers it |
| Navigation | Arrows, OK, Back, Home, Menu and Sleep |
| Playback | Play/pause, rewind and fast forward |
| App tiles | Opens Netflix, Hotstar, ZEE5, Airtel Xstream Play, Sun NXT, YouTube, Spotify or Prime Video. [You can add more](#adding-an-app-tile) |
| Typing | Sends text from the phone's keyboard to the TV |
| Sound | Volume up, volume down and mute, on the TV itself |

Buttons on the remote vibrate when pressed, so you can keep your eyes on the TV.

## Setup

### You need

- An Android phone with Android 8.0 or later, with
  [USB debugging](https://developer.android.com/studio/debug/dev-options) turned on.
- A Fire TV.
- For volume and mute: a TV that supports UPnP (often listed as DLNA).
- **All of these devices on the same home network.** The phone must use its WiFi, not mobile data. A guest network often
  does not work, because many routers keep the devices on it apart.
- A computer with JDK 17 or later and the Android SDK. See [docs/setup.md](docs/setup.md) to install the SDK.

### Build and install

1. Build the app from the root of the project:

   ```sh
   ./gradlew assembleDebug
   ```

2. Connect the phone by USB, accept the prompt on its screen, and find its serial number:

   ```sh
   adb devices
   ```

3. Install the app on that phone. `-r` replaces an earlier version and keeps its pairing:

   ```sh
   adb -s PHONE_SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
   ```

Always name the phone with `-s`: `adb` may also be connected to the Fire TV. For the same reason, avoid
`./gradlew installDebug`, which installs on every connected device.

### First use

1. Turn on the TV and open the app.
2. Enter the MAC addresses of the Fire TV and the TV, then choose **Save**. You can usually find them in each
   device's network settings. Leave a field empty to use the first device found. The Fire TV's address must be one
   that is registered to Amazon.
3. On Android 17 and later, allow access to the local network.
4. Enter the 4-digit PIN shown on the TV.

The app asks for the MAC addresses only once. To change them, choose **MAC addresses** at the bottom of the remote
or on the "Not connected" screen. **Cancel** goes back without changing anything.

Changing the MAC address of the Fire TV starts a new pairing, so the app asks for a PIN again. Changing that of the
TV does not, because the TV needs no pairing.

If the TV stops accepting the pairing, the app shows a new PIN. You can also choose **Pair again** at the
bottom of the remote.

## Adding an app tile

The tiles come from one file, [app_tiles.xml](app/src/main/res/xml/app_tiles.xml), and appear in its order. To add one:

1. Put the logo in `app/src/main/res/drawable-nodpi/`.
   - **Name:** lowercase letters, digits and underscores only, starting with a letter, such as `prime_video.webp`. Do not
     use the same name twice, even with a different extension.
   - **Image:** PNG or WebP, with a transparent background. The tile is dark, so a dark logo is hard to see.
2. Add a line to `app_tiles.xml`. `logo` is the file name without its extension:

   ```xml
   <app name="Prime Video" package="com.amazon.avod" logo="@drawable/prime_video" />
   ```

   `name` is read aloud by screen readers. `package` is the app's package name **on Fire TV**, which can differ from the
   one on phones. With `adb` connected to the Fire TV, this lists those installed:
   `adb -s FIRE_TV_IP:5555 shell pm list packages -3`.
3. Run `./gradlew assembleDebug lint test`, then install the app again. A missing logo fails the build, and other
   mistakes in the file fail a test.

To remove a tile, delete its line and its logo. To reorder them, move the lines.

## Architecture

```mermaid
flowchart LR
    subgraph phone [Phone]
        app["app/<br>screens and connection logic"]
        firetv["firetv/<br>Fire TV client"]
        remote["remote/<br>buttons, volume and mute"]
        queue["volume queue, in app/<br>adds up quick presses"]
        app -- "other buttons" --> firetv
        app -- "volume and mute" --> queue
        queue --> remote
        firetv --> remote
    end
    firetv -- "SSDP, HTTP, HTTPS" --> stick["Fire TV"]
    remote -- "SSDP, SOAP over HTTP" --> tv["TV (UPnP renderer)"]
```

| Module | Contents |
|---|---|
| `app/` | The Android app, in Jetpack Compose. `TvConnection` connects, pairs and sends commands, and the screens show its state. The pairing token and the MAC addresses are stored in SQLite. |
| `firetv/` | Everything specific to Fire TV: discovery, pairing and commands. |
| `remote/` | Everything that is not tied to a brand: the list of buttons, and sound control over UPnP. |

`firetv/` and `remote/` are plain JVM modules, so they can be tested without a phone.

## Protocols

The Fire TV and the TV are separate devices with their own IP addresses, so the app finds and controls each one
separately.

| Step | Fire TV | TV |
|---|---|---|
| Find | SSDP search for a DIAL service | SSDP search for a UPnP `MediaRenderer`, on the first volume or mute press |
| Wake | HTTP on port 8009 | Not supported |
| Authorize | PIN exchanged for a token | None |
| Control | JSON over HTTPS on port 8080 | SOAP over HTTP, using the UPnP `RenderingControl` service |

- **SSDP** finds devices by sending a multicast message that they answer with their address.
- **The MAC address decides which device is used.** The app collects the answers and keeps the device whose MAC
  address you entered. If none matches, it reports that no device was found and does not use another one.
- **Without a MAC address, the app uses the IP address of the first match:**
  - **Fire TV:** the first DIAL device that looks like an Amazon one, preferring one whose description names Amazon as
    the manufacturer.
  - **TV:** the first UPnP renderer that answers and has volume control.
- **The MAC address comes from the device's answer to the DIAL search,** because Android does not let apps look it up.
  The TV's renderer does not send one, so the app also searches for DIAL and matches the two answers by IP address.
- **Quick volume presses are combined.** The first is sent at once. Those made in the next 250 ms, or while the TV is
  still busy, are added up and sent as one change, because many quick requests can overload a TV. The app also remembers
  the volume for 2 seconds after each change instead of asking for it again, and keeps the connection open.
- **A command that the device may have received is never sent again.** Losing a press is better than doubling it.
- **The Fire TV API is unofficial.** Amazon does not publish it, and an update could change it.

## Product specs

The app was developed with these devices. Others may behave differently.

**Fire TV**

| Spec | Value |
|---|---|
| Model | AFTT (Fire TV Stick, 2nd generation) |
| Fire OS | 5.2.9.5 (688805020) |
| Android version | 5.1.1 (API level 22) |
| Build | LVY48F |
| CPU ABI | armeabi-v7a |

**UPnP TV**

| Spec | Value |
|---|---|
| Model | Sony Bravia KLV-40R562C |

## Limitations

- It works with one Fire TV at a time. Support for multiple Renderer + Fire TV combinations can be made possible, but due to no use case, it is made out of scope for this version.
- Both devices must come with the right protocols built in, because the app cannot add them. The Fire TV must support
  DIAL, or the app cannot find it. The TV must be a UPnP `MediaRenderer` with volume control, or the volume and mute
  buttons do not work. To choose the TV by MAC address, it must support DIAL too.
- Without a MAC address, the app uses the first matching device, which may be the wrong one if there are several. For
  example, it could pick a second Fire TV, or a speaker instead of the TV. Enter the MAC address to avoid this.
- A device can only be chosen by MAC address if it sends that address in its DIAL answer, which devices do when
  Wake-on-LAN is turned on. For any other device, leave the field empty, or the app will not find it.
- The app only accepts a Fire TV MAC address that is registered to Amazon. It may refuse a Fire TV whose network
  hardware is registered to another manufacturer, such as a TV with Fire TV built in, or one newer than the app's
  list. If that happens, add the first half of its MAC address, in the form `AA:BB:CC`, on its own line in
  [amazon-ouis.txt](firetv/src/main/resources/firetv/amazon-ouis.txt), then build and install the app again. Or leave
  the field empty, which works if the app can recognize the Fire TV in another way.
- The mute button does not show whether the TV is muted.
- The Fire TV's certificate cannot be verified, so someone on your network could pose as it. Use the app only on
  a network you trust.
- Voice control is not supported.

## Development

Build, lint and run all tests:

```sh
./gradlew assembleDebug lint test
```

- [docs/setup.md](docs/setup.md): development setup, tests and the discovery command
- [firetv/README.md](firetv/README.md): using the Fire TV client, its behaviour and timings
- [firetv/openapi.yaml](firetv/openapi.yaml): the Fire TV API
- [firetv/discovery.md](firetv/discovery.md): how a Fire TV is recognized

## License

[Apache License 2.0](LICENSE). This project is not affiliated with Amazon.
