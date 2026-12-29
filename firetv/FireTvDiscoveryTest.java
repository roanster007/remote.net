package firetv;

import com.sun.net.httpserver.HttpServer;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/** Dependency-free tests against a fake device on loopback. Exits non-zero if any test fails. */
public final class FireTvDiscoveryTest {
    private static final String CLING = "SERVER: Linux/3.10.54 UPnP/1.0 Cling/2.0\r\n";
    private static int failures;

    private interface Test {
        void run() throws Exception;
    }

    public static void main(String[] args) {
        test("header names are case-insensitive and values keep their colons", () -> equal(
                "http://192.168.1.40:60000/x",
                FireTvDiscovery.parseHeaders("HTTP/1.1 200 OK\r\nLocation: http://192.168.1.40:60000/x\r\n")
                        .get("LOCATION")));
        test("each signature matches on its own", () -> {
            equal(true, matches(CLING));
            equal(true, matches("LOCATION: http://192.168.1.40:60000/upnp/dev/abc/desc"));
            equal(true, matches("WAKEUP: MAC=FC:65:DE:00:00:01;Timeout=10"));
        });
        test("other devices do not match", () -> {
            equal(false, matches("SERVER: Linux UPnP/1.0 Sony-BDV/2.0\r\nLOCATION: http://192.168.1.9:8008/dd.xml"));
            equal(false, matches("WAKEUP: MAC=00:11:22:33:44:55"));
            equal(false, matches("garbage"));
        });
        test("WiFi Direct address is never returned", () -> {
            equal(null, FireTvDiscovery.lanAddress("192.168.49.1", null));
            equal(null, FireTvDiscovery.lanAddress("192.168.49.1", "http://192.168.49.1:60000/x"));
            equal("192.168.1.40", FireTvDiscovery.lanAddress("192.168.49.1", "http://192.168.1.40:60000/x"));
        });
        test("bad LOCATION falls back to the sender", () -> {
            equal("192.168.1.40", FireTvDiscovery.lanAddress("192.168.1.40", "http://not a url"));
            equal("192.168.1.40", FireTvDiscovery.lanAddress("192.168.1.40", "http://tv.local/x"));
        });
        test("Amazon device is found once, with its name", () -> {
            List<FireTvDiscovery.Device> found = discover(200, "Amazon");
            equal(1, found.size());
            equal("127.0.0.1", found.get(0).ip);
            equal("Tom & Jo's Fire TV", found.get(0).name);
            equal(true, found.get(0).verified);
        });
        test("Cling device from another vendor is rejected", () -> equal(0, discover(200, "Acme").size()));
        test("device is still returned, unverified, when its description fails", () -> {
            List<FireTvDiscovery.Device> found = discover(500, "Amazon");
            equal(1, found.size());
            equal(null, found.get(0).name);
            equal(false, found.get(0).verified);
        });
        test("silence ends at the timeout with an empty list", () -> {
            try (DatagramSocket silent = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
                long start = System.nanoTime();
                equal(0, search(silent, 200).size());
                equal(true, System.nanoTime() - start < 2_000_000_000L);
            }
        });
        test("constant unrelated traffic cannot extend the timeout", () -> {
            try (DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
                respond(socket, "SERVER: other\r\n", true);
                long start = System.nanoTime();
                equal(0, search(socket, 300).size());
                equal(true, System.nanoTime() - start < 2_000_000_000L);
            }
        });
        test("non-positive timeout is rejected", () -> {
            try {
                FireTvDiscovery.discover(0);
            } catch (IllegalArgumentException expected) {
                return;
            }
            throw new AssertionError("no exception");
        });
        System.out.println(failures == 0 ? "All tests passed" : failures + " failed");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static boolean matches(String response) {
        return FireTvDiscovery.looksLikeFireTv(FireTvDiscovery.parseHeaders(response));
    }

    private static List<FireTvDiscovery.Device> search(DatagramSocket fake, int timeoutMs) throws Exception {
        return FireTvDiscovery.discover(
                new InetSocketAddress(fake.getLocalAddress(), fake.getLocalPort()), timeoutMs, line -> {});
    }

    /** Runs a discovery against a fake device whose description has this status and manufacturer. */
    private static List<FireTvDiscovery.Device> discover(int status, String manufacturer) throws Exception {
        byte[] xml = ("<root><device><friendlyName>Tom &amp; Jo&apos;s Fire TV</friendlyName><manufacturer>"
                + manufacturer + "</manufacturer></device></root>").getBytes(StandardCharsets.UTF_8);
        HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        http.createContext("/desc", exchange -> {
            exchange.sendResponseHeaders(status, xml.length);
            exchange.getResponseBody().write(xml);
            exchange.close();
        });
        http.start();
        try (DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            respond(socket, CLING + "LOCATION: http://127.0.0.1:" + http.getAddress().getPort() + "/desc\r\n", false);
            return search(socket, 300);
        } finally {
            http.stop(0);
        }
    }

    /** Answers each search, or keeps answering the first one until the socket closes. */
    private static void respond(DatagramSocket socket, String headers, boolean flood) {
        byte[] reply = ("HTTP/1.1 200 OK\r\n" + headers + "\r\n").getBytes(StandardCharsets.UTF_8);
        Thread thread = new Thread(() -> {
            try {
                while (true) {
                    DatagramPacket request = new DatagramPacket(new byte[1024], 1024);
                    socket.receive(request);
                    do {
                        socket.send(new DatagramPacket(reply, reply.length, request.getSocketAddress()));
                        if (flood) {
                            Thread.sleep(10);
                        }
                    } while (flood);
                }
            } catch (Exception e) {
                // The test closed the socket.
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("expected " + expected + " but got " + actual);
        }
    }

    private static void test(String name, Test test) {
        try {
            test.run();
            System.out.println("ok    " + name);
        } catch (Exception | AssertionError e) {
            failures++;
            System.out.println("FAIL  " + name + ": " + e);
        }
    }
}
