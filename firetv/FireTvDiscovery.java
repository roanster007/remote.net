package firetv;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds Fire TVs on the local network over SSDP. The protocol is described in discovery.md.
 *
 * <p>Uses only APIs that also exist on Android, so the app can reuse it unchanged. Calls block, so
 * the app must not make them on the main thread.
 */
public final class FireTvDiscovery {
    public static final int DEFAULT_TIMEOUT_MS = 3000;

    private static final InetSocketAddress SSDP = new InetSocketAddress("239.255.255.250", 1900);
    private static final int DESCRIPTION_TIMEOUT_MS = 2000;
    private static final int MAX_DESCRIPTION_BYTES = 64 * 1024;

    private static final String SEARCH = "M-SEARCH * HTTP/1.1\r\n"
            + "HOST: 239.255.255.250:1900\r\n"
            + "MAN: \"ssdp:discover\"\r\n"
            + "MX: 2\r\n"
            + "ST: urn:dial-multiscreen-org:service:dial:1\r\n"
            + "\r\n";

    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
    private static final Pattern MAC =
            Pattern.compile("MAC=\"?([0-9a-f]{2}[:-][0-9a-f]{2}[:-][0-9a-f]{2})", Pattern.CASE_INSENSITIVE);
    private static final Set<String> AMAZON_OUIS = new HashSet<>(Arrays.asList(
            "74:d6:37", "fc:65:de", "f0:27:2d", "84:d6:d0", "44:65:0d", "68:37:e9", "a0:02:dc", "0c:47:c9",
            "34:d2:70", "50:dc:e7", "68:54:fd", "74:c2:46", "88:71:e5", "ac:63:be", "b4:7c:9c", "f0:81:73"));

    private FireTvDiscovery() {}

    /** A discovered Fire TV. */
    public static final class Device {
        public final String ip;
        /** Name set by the owner, or null if the device description could not be read. */
        public final String name;
        /** True if the device description named Amazon as the manufacturer. */
        public final boolean verified;

        Device(String ip, String name, boolean verified) {
            this.ip = ip;
            this.name = name;
            this.verified = verified;
        }
    }

    /**
     * Searches for the whole timeout, then reads each match's description.
     *
     * @return the Fire TVs found, or an empty list if none answered
     * @throws IOException if the search could not be sent, for example with no network
     */
    public static List<Device> discover(int timeoutMs) throws IOException {
        return discover(SSDP, timeoutMs, line -> {});
    }

    static List<Device> discover(InetSocketAddress target, int timeoutMs, Consumer<String> log)
            throws IOException {
        if (timeoutMs <= 0) {
            throw new IllegalArgumentException("timeout must be positive");
        }
        List<Device> devices = new ArrayList<>();
        for (Map.Entry<String, String> match : search(target, timeoutMs, log).entrySet()) {
            Device device = describe(match.getKey(), match.getValue(), log);
            if (device != null) {
                devices.add(device);
            }
        }
        return devices;
    }

    /** Returns LAN address to LOCATION URL (may be null) for each responder that looks like a Fire TV. */
    private static Map<String, String> search(InetSocketAddress target, int timeoutMs, Consumer<String> log)
            throws IOException {
        Map<String, String> matches = new LinkedHashMap<>();
        try (DatagramSocket socket = new DatagramSocket()) {
            byte[] search = SEARCH.getBytes(StandardCharsets.US_ASCII);
            // UDP over WiFi drops packets, so ask twice. Duplicate answers collapse in the map.
            for (int i = 0; i < 2; i++) {
                socket.send(new DatagramPacket(search, search.length, target));
            }

            // One overall deadline: a per-packet timeout never ends on a network that keeps talking.
            long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
            byte[] buffer = new byte[4096];
            while (true) {
                long remainingMs = (deadline - System.nanoTime()) / 1_000_000L;
                if (remainingMs <= 0) {
                    return matches;
                }
                socket.setSoTimeout((int) remainingMs);
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException e) {
                    return matches;
                }
                String sender = packet.getAddress().getHostAddress();
                Map<String, String> headers = parseHeaders(
                        new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8));
                String ip = looksLikeFireTv(headers) ? lanAddress(sender, headers.get("LOCATION")) : null;
                log.accept((ip == null ? "ignored " : "matched ") + sender + " " + headers);
                if (ip != null) {
                    matches.putIfAbsent(ip, headers.get("LOCATION"));
                }
            }
        }
    }

    static Map<String, String> parseHeaders(String response) {
        Map<String, String> headers = new HashMap<>();
        for (String line : response.split("\r?\n")) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                headers.put(line.substring(0, colon).trim().toUpperCase(Locale.ROOT),
                        line.substring(colon + 1).trim());
            }
        }
        return headers;
    }

    static boolean looksLikeFireTv(Map<String, String> headers) {
        if (headers.getOrDefault("SERVER", "").contains("Cling/")
                || headers.getOrDefault("LOCATION", "").contains(":60000/upnp/dev/")) {
            return true;
        }
        Matcher mac = MAC.matcher(headers.getOrDefault("WAKEUP", ""));
        return mac.find()
                && AMAZON_OUIS.contains(mac.group(1).toLowerCase(Locale.ROOT).replace('-', ':'));
    }

    /**
     * Picks the address other devices can reach, or null if there is none. Fire TVs also answer from
     * their WiFi Direct interface (192.168.49.1), where LOCATION may still hold the LAN address.
     */
    static String lanAddress(String sender, String location) {
        String host = null;
        if (location != null) {
            try {
                host = URI.create(location).getHost();
            } catch (IllegalArgumentException e) {
                // Malformed LOCATION: fall back to the sender.
            }
        }
        String ip = host != null && IPV4.matcher(host).matches() ? host : sender;
        return ip.startsWith("192.168.49.") ? null : ip;
    }

    /** Returns null if the description shows that this is not an Amazon device. */
    private static Device describe(String ip, String location, Consumer<String> log) {
        String xml;
        try {
            xml = fetch(location);
        } catch (IOException | IllegalArgumentException e) {
            // The headers already matched, so an unreadable description only costs us the name.
            log.accept("no description for " + ip + ": " + e);
            return new Device(ip, null, false);
        }
        String manufacturer = tag(xml, "manufacturer");
        // Cling is a general-purpose UPnP library, so other vendors' devices match the headers too.
        if (manufacturer != null && !manufacturer.toLowerCase(Locale.ROOT).contains("amazon")) {
            log.accept("rejected " + ip + ": made by " + manufacturer);
            return null;
        }
        return new Device(ip, tag(xml, "friendlyName"), manufacturer != null);
    }

    private static String fetch(String location) throws IOException {
        if (location == null || !location.startsWith("http://")) {
            throw new IOException("no usable LOCATION");
        }
        HttpURLConnection connection = (HttpURLConnection) URI.create(location).toURL().openConnection();
        connection.setConnectTimeout(DESCRIPTION_TIMEOUT_MS);
        connection.setReadTimeout(DESCRIPTION_TIMEOUT_MS);
        connection.setInstanceFollowRedirects(false);
        try {
            if (connection.getResponseCode() != 200) {
                throw new IOException("HTTP " + connection.getResponseCode());
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int n;
                while (out.size() < MAX_DESCRIPTION_BYTES && (n = in.read(buffer)) != -1) {
                    out.write(buffer, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    // Two flat text fields don't justify an XML parser, whose safe settings differ on Android.
    static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + name + ">\\s*([^<]*?)\\s*</" + name + ">").matcher(xml);
        if (!m.find() || m.group(1).isEmpty()) {
            return null;
        }
        return m.group(1).replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&");
    }

    /** Terminal entry point. Exit codes: 0 found, 1 none found, 2 bad usage or network error. */
    public static void main(String[] args) {
        int timeoutMs = DEFAULT_TIMEOUT_MS;
        Consumer<String> log = line -> {};
        try {
            for (int i = 0; i < args.length; i++) {
                if (args[i].equals("--verbose")) {
                    log = System.err::println;
                } else if (args[i].equals("--timeout") && i + 1 < args.length) {
                    timeoutMs = Integer.parseInt(args[++i]);
                } else {
                    throw new IllegalArgumentException("unknown or incomplete option " + args[i]);
                }
            }
            List<Device> devices = discover(SSDP, timeoutMs, log);
            for (Device d : devices) {
                System.out.println(d.ip + "\t" + (d.name == null ? "(unknown name)" : d.name)
                        + (d.verified ? "" : "\t(unverified)"));
            }
            if (devices.isEmpty()) {
                System.err.println("No Fire TV found. Check that it is on and on the same network.");
                System.exit(1);
            }
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println("Usage: java firetv/FireTvDiscovery.java [--timeout MS] [--verbose]");
            System.exit(2);
        } catch (IOException e) {
            System.err.println("Discovery failed: " + e.getMessage());
            System.exit(2);
        }
    }
}
