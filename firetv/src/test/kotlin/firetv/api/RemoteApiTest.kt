package firetv.api

import firetv.FakeTv
import firetv.FireTvRejectedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RemoteApiTest {
    @Test
    fun `each action sends its documented value without a body`() {
        val documented = listOf(
            "dpad_up", "dpad_down", "dpad_left", "dpad_right", "select", "home", "back", "menu", "sleep",
        )
        assertEquals(documented.size, RemoteAction.entries.size)
        for ((action, value) in RemoteAction.entries.zip(documented)) {
            val tv = FakeTv()
            tv.paired.remote.press(action)
            tv.assertCommand("/v1/FireTV?action=$value", json = null)
        }
    }

    @Test
    fun `press reports a rejection`() {
        val tv = FakeTv().replies(403, "")
        assertThrows(FireTvRejectedException::class.java) { tv.paired.remote.press(RemoteAction.HOME) }
    }
}
