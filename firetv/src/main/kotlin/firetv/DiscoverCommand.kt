package firetv

import java.io.IOException
import kotlin.system.exitProcess
import remote.ssdp.SsdpSearch

/** Lists the Fire TVs on this network. Run it with `./gradlew -q :firetv:discover`. */
internal fun main(args: Array<String>) {
    var timeoutMs = SsdpSearch.DEFAULT_TIMEOUT_MS
    var log: (String) -> Unit = {}
    try {
        val options = args.iterator()
        while (options.hasNext()) {
            when (val option = options.next()) {
                "--verbose" -> log = System.err::println
                "--timeout" -> timeoutMs = requireNotNull(if (options.hasNext()) options.next().toIntOrNull() else null) {
                    "--timeout needs a number of milliseconds"
                }
                else -> throw IllegalArgumentException("unknown option $option")
            }
        }
        val devices = FireTvDiscovery.discover(mac = null, SsdpSearch(timeoutMs), log)
        for (device in devices) {
            println("${device.ip}\t${device.name ?: "(unknown name)"}${if (device.verified) "" else "\t(unverified)"}")
        }
        if (devices.isEmpty()) fail("No Fire TV found. Check that it is on and on the same network.")
    } catch (e: IllegalArgumentException) {
        fail("${e.message}\nOptions: [--timeout MS] [--verbose]")
    } catch (e: IOException) {
        fail("Discovery failed: ${e.message}")
    }
}

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(1)
}
