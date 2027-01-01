package firetv

import remote.MacAddress

/** Recognizes Amazon's MAC addresses. */
public object AmazonDevices {
    /** The first half of a MAC address is registered to the manufacturer. See the file for its source. */
    private val prefixes: Set<String> by lazy {
        val file = checkNotNull(javaClass.getResourceAsStream("/firetv/amazon-ouis.txt")) { "amazon-ouis.txt is missing" }
        file.bufferedReader().useLines { lines -> lines.filterNot { it.isBlank() || it.startsWith("#") }.toSet() }
    }

    /** Whether [mac] is registered to Amazon. That includes its other devices, such as Echo. May read a file. */
    public fun include(mac: MacAddress): Boolean = mac.toString().take(PREFIX_LENGTH) in prefixes

    private const val PREFIX_LENGTH = "AA:BB:CC".length
}
