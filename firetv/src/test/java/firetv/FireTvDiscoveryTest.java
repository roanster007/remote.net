package firetv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.Test;

/** Tests against a fake device on loopback. */
public final class FireTvDiscoveryTest {
    private static final String CLING = "SERVER: Linux/3.10.54 UPnP/1.0 Cling/2.0\r\n";

    @Test
    public void headerNamesAreCaseInsensitiveAndValuesKeepTheirColons() {
        assertEquals("http://192.168.1.40:60000/x",
                FireTvDiscovery.parseHeaders("HTTP/1.1 200 OK\r\nLocation: http://192.168.1.40:60000/x\r\n")
                        .get("LOCATION"));
    }

    @Test
    public void eachSignatureMatchesOnItsOwn() {
        assertEquals(true, matches(CLING));
        assertEquals(true, matches("LOCATION: http://192.168.1.40:60000/upnp/dev/abc/desc"));
        assertEquals(true, matches("WAKEUP: MAC=FC:65:DE:00:00:01;Timeout=10"));
    }

    @Test
    public void otherDevicesDoNotMatch() {
        assertEquals(false,
                matches("SERVER: Linux UPnP/1.0 Sony-BDV/2.0\r\nLOCATION: http://192.168.1.9:8008/dd.xml"));
        assertEquals(false, matches("WAKEUP: MAC=00:11:22:33:44:55"));
        assertEquals(false, matches("garbage"));
    }

    @Test
    public void wifiDirectAddressIsNeverReturned() {
        assertNull(FireTvDiscovery.lanAddress("192.168.49.1", null));
        assertNull(FireTvDiscovery.lanAddress("192.168.49.1", "http://192.168.49.1:60000/x"));
        assertEquals("192.168.1.40",
                FireTvDiscovery.lanAddress("192.168.49.1", "http://192.168.1.40:60000/x"));
    }

    @Test
    public void badLocationFallsBackToTheSender() {
        assertEquals("192.168.1.40", FireTvDiscovery.lanAddress("192.168.1.40", "http://not a url"));
        assertEquals("192.168.1.40", FireTvDiscovery.lanAddress("192.168.1.40", "http://tv.local/x"));
    }

    @Test
    public void amazonDeviceIsFoundOnceWithItsName() throws Exception {
        List<FireTvDiscovery.Device> found = discover(200, "Amazon");
        assertEquals(1, found.size());
        assertEquals("127.0.0.1", found.get(0).ip);
        assertEquals("Tom & Jo's Fire TV", found.get(0).name);
        assertEquals(true, found.get(0).verified);
    }

    @Test
    public void clingDeviceFromAnotherVendorIsRejected() throws Exception {
        assertEquals(0, discover(200, "Acme").size());
    }

    @Test
    public void deviceIsStillReturnedUnverifiedWhenItsDescriptionFails() throws Exception {
        List<FireTvDiscovery.Device> found = discover(500, "Amazon");
        assertEquals(1, found.size());
        assertNull(found.get(0).name);
        assertEquals(false, found.get(0).verified);
    }

    @Test
    public void silenceEndsAtTheTimeoutWithAnEmptyList() throws Exception {
        try (DatagramSocket silent = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            long start = System.nanoTime();
            assertEquals(0, search(silent, 200).size());
            assertTrue(System.nanoTime() - start < 2_000_000_000L);
        }
    }

    @Test
    public void constantUnrelatedTrafficCannotExtendTheTimeout() throws Exception {
        try (DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            respond(socket, "SERVER: other\r\n", true);
            long start = System.nanoTime();
            assertEquals(0, search(socket, 300).size());
            assertTrue(System.nanoTime() - start < 2_000_000_000L);
        }
    }

    @Test
    public void nonPositiveTimeoutIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> FireTvDiscovery.discover(0));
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
}
