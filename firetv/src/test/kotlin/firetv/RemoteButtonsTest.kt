package firetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import remote.RemoteButton

class RemoteButtonsTest {
    @Test
    fun `every button sends its own command`() {
        val scan = { direction: String -> """{"direction":"$direction","keyAction":{"keyActionType":"keyDown"}}""" }
        val expected = mapOf(
            RemoteButton.UP to ("/v1/FireTV?action=dpad_up" to null),
            RemoteButton.DOWN to ("/v1/FireTV?action=dpad_down" to null),
            RemoteButton.LEFT to ("/v1/FireTV?action=dpad_left" to null),
            RemoteButton.RIGHT to ("/v1/FireTV?action=dpad_right" to null),
            RemoteButton.SELECT to ("/v1/FireTV?action=select" to null),
            RemoteButton.BACK to ("/v1/FireTV?action=back" to null),
            RemoteButton.HOME to ("/v1/FireTV?action=home" to null),
            RemoteButton.MENU to ("/v1/FireTV?action=menu" to null),
            RemoteButton.SLEEP to ("/v1/FireTV?action=sleep" to null),
            RemoteButton.REWIND to ("/v1/media?action=scan" to scan("back")),
            RemoteButton.PLAY_PAUSE to ("/v1/media?action=play" to null),
            RemoteButton.FAST_FORWARD to ("/v1/media?action=scan" to scan("forward")),
        )
        assertEquals(RemoteButton.entries.toSet(), expected.keys)
        for ((button, request) in expected) {
            val tv = FakeTv()
            tv.paired.press(button)
            tv.assertCommand(request.first, request.second)
        }
    }

    @Test
    fun `press reports a rejection`() {
        val tv = FakeTv().replies(500, "")
        assertThrows(FireTvRejectedException::class.java) { tv.paired.press(RemoteButton.HOME) }
    }
}
