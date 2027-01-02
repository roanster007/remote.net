package remote.volume

import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import remote.MacAddress

class UpnpVolumeControlTest {
    private val tv = FakeRenderer(volume = 7)
    private var searches = 0
    private var time = 0L
    private val control = UpnpVolumeControl(now = { time }) { searches++; tv.renderer }

    @After
    fun stop() = tv.close()

    @Test
    fun `volume goes up and down from what the TV reports, searching only once`() {
        control.change(1)
        assertEquals(8, tv.volume)
        // Changed with the TV's own remote.
        tv.volume = 20
        time += 2_000
        control.change(-1)

        assertEquals(19, tv.volume)
        assertEquals(listOf("GetVolume", "SetVolume", "GetVolume", "SetVolume"), tv.actions)
        assertEquals(1, searches)
    }

    @Test
    fun `nothing is set beyond either end of the range`() {
        tv.volume = 100
        control.change(1)
        tv.volume = 0
        time += 2_000
        control.change(-1)

        assertEquals(listOf("GetVolume", "GetVolume"), tv.actions)
    }

    @Test
    fun `quick presses ask for the volume only once, each keeping it for two more seconds`() {
        repeat(3) {
            control.change(1)
            time += 1_999
        }
        assertEquals(10, tv.volume)
        assertEquals(listOf("GetVolume", "SetVolume", "SetVolume", "SetVolume"), tv.actions)
    }

    @Test
    fun `the volume is asked for again if the clock was set back`() {
        control.change(1)
        time -= 60_000
        control.change(1)
        assertEquals(2, tv.actions.count { it == "GetVolume" })
    }

    @Test
    fun `the volume is asked for again after a failure`() {
        control.change(1)
        tv.failSet = true
        assertThrows(IOException::class.java) { control.change(1) }
        tv.failSet = false
        tv.volume = 50
        control.change(1)
        assertEquals(51, tv.volume)
    }

    @Test
    fun `all commands share one connection, and a failed one closes it`() {
        control.change(1)
        control.toggleMute()
        time += 2_000
        control.change(1)
        assertEquals(1, tv.connections.size)

        tv.status = 500
        assertThrows(IOException::class.java) { control.change(1) }
        tv.status = 200
        control.change(1)
        assertEquals(2, tv.connections.size)
    }

    @Test
    fun `no renderer is an error, and the next press searches again`() {
        val control = UpnpVolumeControl { if (searches++ == 0) null else tv.renderer }
        assertThrows(NoVolumeDeviceException::class.java) { control.change(1) }
        control.change(1)

        assertEquals(8, tv.volume)
    }

    @Test
    fun `a TV that moved is an error, and the next press finds its new address`() {
        FakeRenderer(volume = 30).use { moved ->
            val control = UpnpVolumeControl { if (searches++ == 0) tv.renderer else moved.renderer }
            control.change(1)
            tv.close()
            assertThrows(IOException::class.java) { control.change(1) }
            assertEquals(1, searches)
            control.change(1)

            assertEquals(31, moved.volume)
            assertEquals(2, searches)
        }
    }

    @Test
    fun `a volume that could not be set is not set again, and the next press searches again`() {
        tv.failSet = true
        assertThrows(IOException::class.java) { control.change(1) }
        assertEquals(listOf("GetVolume", "SetVolume"), tv.actions)
        tv.failSet = false
        control.change(1)

        assertEquals(8, tv.volume)
        assertEquals(2, searches)
    }

    @Test
    fun `a refusal is an error, and the next press searches again`() {
        tv.status = 500
        assertThrows(IOException::class.java) { control.change(1) }
        assertEquals(7, tv.volume)
        tv.status = 200
        control.change(1)

        assertEquals(8, tv.volume)
        assertEquals(2, searches)
    }

    @Test
    fun `a reply without a volume is an error and sets nothing`() {
        tv.volumeReply = { "<CurrentVolume></CurrentVolume>" }
        assertThrows(IOException::class.java) { control.change(1) }

        assertEquals(listOf("GetVolume"), tv.actions)
    }

    @Test
    fun `mute toggles what the TV reports and leaves the volume alone`() {
        control.toggleMute()
        assertEquals(true, tv.muted)
        control.toggleMute()
        assertEquals(false, tv.muted)
        // Muted with the TV's own remote.
        tv.muted = true
        control.toggleMute()

        assertEquals(false, tv.muted)
        assertEquals(7, tv.volume)
        assertEquals(listOf("GetMute", "SetMute"), tv.actions.distinct())
        assertEquals(1, searches)
    }

    @Test
    fun `mute understands every UPnP boolean`() {
        for ((reply, muted) in listOf("true" to true, "YES" to true, "false" to false, "no" to false)) {
            tv.muteReply = { "<CurrentMute>$reply</CurrentMute>" }
            assertEquals(muted, tv.renderer.isMuted())
        }
    }

    @Test
    fun `a mute that fails is not sent again, and the next press searches again`() {
        tv.failSet = true
        assertThrows(IOException::class.java) { control.toggleMute() }
        assertEquals(listOf("GetMute", "SetMute"), tv.actions)
        tv.failSet = false
        control.toggleMute()

        assertEquals(true, tv.muted)
        assertEquals(2, searches)
    }

    @Test
    fun `a reply without a mute state is an error and sets nothing`() {
        tv.muteReply = { "<CurrentMute></CurrentMute>" }
        assertThrows(IOException::class.java) { control.toggleMute() }

        assertEquals(listOf("GetMute"), tv.actions)
    }

    @Test
    fun `changing the TV's MAC address makes the next press search for that TV`() {
        FakeRenderer(volume = 30).use { other ->
            val otherMac = MacAddress.parse("60:6D:C7:00:00:02")
            var mac: MacAddress? = null
            val control = UpnpVolumeControl({ mac }) { searches++; if (it == otherMac) other.renderer else tv.renderer }
            control.change(1)
            mac = otherMac
            control.change(1)
            control.change(1)

            assertEquals(8, tv.volume)
            assertEquals(32, other.volume)
            assertEquals(2, searches)
        }
    }

    @Test
    fun `a TV that is off is an error`() {
        tv.close()
        assertThrows(IOException::class.java) { control.change(1) }
    }
}
