# Technical Specification: Fire TV Local Network Discovery via SSDP

## 1. Objective
Implement a local network discovery function that broadcasts an SSDP (Simple Service Discovery Protocol) `M-SEARCH` multicast packet, parses the HTTP-like UDP responses, filters out non-Fire TV UPnP devices (such as Smart TVs or routers), and returns the Fire TV's routable LAN IPv4 address.

The search itself is shared with the TV and lives in `remote/` (`SsdpSearch.kt`). `FireTvDiscovery.kt` applies the rules below.

## 2. Network Protocol & Packet Format
- **Transport:** UDP IPv4
- **Multicast Address:** `239.255.255.250`
- **Multicast Port:** `1900`
- **Socket Timeout:** `3.0` seconds (configurable; `MX` header set to `2`)
- **Payload (CRLF line endings `\r\n` are strictly required):**
```http
M-SEARCH * HTTP/1.1\r\n
HOST: 239.255.255.250:1900\r\n
MAN: "ssdp:discover"\r\n
MX: 2\r\n
ST: urn:dial-multiscreen-org:service:dial:1\r\n
\r\n
```

## 3. Filtering & Identification Rules
**If the user entered the Fire TV's MAC address,** only the device whose `WAKEUP` header contains it is used, and the
signatures below are not checked. The address itself is checked when it is entered: its prefix must be in
`src/main/resources/firetv/amazon-ouis.txt`. The rest of this section is for when there is no MAC address.

Multiple devices on the LAN (e.g., Sony/Samsung/LG TVs, Chromecast, routers) will respond to the `dial:1` search target. Apply the following rules to isolate the Amazon Fire TV:

1. **Identify Fire TV Signatures (Match Any):**
   - **`SERVER` header** contains `Cling/` (Amazon Fire OS runs its DIAL/Whisperplay server on the `Cling/2.0` UPnP stack, e.g., `SERVER: Linux/3.10.54 UPnP/1.0 Cling/2.0`).
   - **`LOCATION` header** uses port `:60000` with path `/upnp/dev/` (e.g., `http://192.168.1<uuid>/desc`).
   - **`WAKEUP` header** (if present) contains a `MAC=` address whose prefix is in `amazon-ouis.txt`.

2. **Handle Dual-Interface Duplicate Responses (CRITICAL EDGE CASE):**
   - Fire TV devices broadcast simultaneously on their primary home Wi-Fi interface (`wlan0`, e.g., `192.168.1.40`) **and** their internal Wi-Fi Direct peer-to-peer interface (`p2p0`, hardcoded to `192.168.49.1`).
   - Both responses share the exact same `USN` UUID, and the `192.168.49.1` packet may arrive first.
   - **Rule:** Ignore any packet where the source IP (`addr[0]`) is in the `192.168.49.0/24` subnet, **OR** extract the target IP directly from the `LOCATION:` header URL (`http://<LAN_IP>:60000/...`), which always contains the routable LAN IP address.

3. **Optional XML Verification (If Multiple Fire TVs Exist):**
   - Fetch the XML document at the `LOCATION` URL (`GET http://192.168.1<uuid>/desc`).
   - Parse the `<friendlyName>` (e.g., `"Living Room Fire TV"`) and `<manufacturer>` (`"Amazon"`) tags to confirm the exact device.

## 4. Reference Implementation (Python)
```python
import socket
from urllib.parse import urlparse


def discover_firetv_ip(timeout: float = 3.0) -> str | None:
    multicast_group = ("239.255.255.250", 1900)
    payload = (
        "M-SEARCH * HTTP/1.1\r\n"
        "HOST: 239.255.255.250:1900\r\n"
        'MAN: "ssdp:discover"\r\n'
        "MX: 2\r\n"
        "ST: urn:dial-multiscreen-org:service:dial:1\r\n"
        "\r\n"
    ).encode("utf-8")

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    sock.settimeout(timeout)

    try:
        sock.sendto(payload, multicast_group)
        while True:
            data, addr = sock.recvfrom(4096)
            sender_ip = addr[0]

            # Skip Fire TV's internal Wi-Fi Direct p2p0 interface
            if sender_ip.startswith("192.168.49."):
                continue

            response = data.decode("utf-8", errors="ignore")
            headers = {}
            for line in response.split("\r\n"):
                if ":" in line:
                    k, v = line.split(":", 1)
                    headers[k.strip().upper()] = v.strip()

            server = headers.get("SERVER", "")
            location = headers.get("LOCATION", "")

            # Match Fire OS Cling UPnP stack or port 60000 DIAL endpoint
            if "Cling/" in server or ":60000/upnp/dev/" in location:
                if location:
                    parsed = urlparse(location)
                    if parsed.hostname and not parsed.hostname.startswith("192.168.49."):
                        return parsed.hostname
                return sender_ip
    except socket.timeout:
        return None
    finally:
        sock.close()
```

## 5. Expected Output & Implementation Notes
- **Return Value:** A string containing the Fire TV's IPv4 address (e.g., `"192.168.1.40"`), or `None` if no Fire TV responds within the timeout.
- **Caching:** Cache the discovered IP locally and only re-run `discover_firetv_ip()` if a subsequent connection attempt fails or times out, avoiding a 3-second delay on every button press.
- **Multiple Fire TVs:** If the household has more than one Fire TV, modify `discover_firetv_ip()` to collect all matching `LOCATION` URLs into a list, fetch their XML descriptors, and return a list of `{"ip": ..., "name": ...}` objects.
