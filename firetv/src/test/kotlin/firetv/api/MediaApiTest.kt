package firetv.api

import firetv.FakeTv
import firetv.FireTvRejectedException
import org.junit.Assert.assertThrows
import org.junit.Test

class MediaApiTest {
    private val tv = FakeTv()

    @Test
    fun `playPause sends play without a body`() {
        tv.paired.media.playPause()
        tv.assertCommand("/v1/media?action=play", json = null)
    }

    @Test
    fun `fastForward scans forward`() {
        tv.paired.media.fastForward()
        tv.assertCommand(
            "/v1/media?action=scan",
            """{"direction":"forward","keyAction":{"keyActionType":"keyDown"}}""",
        )
    }

    @Test
    fun `rewind scans back`() {
        tv.paired.media.rewind()
        tv.assertCommand(
            "/v1/media?action=scan",
            """{"direction":"back","keyAction":{"keyActionType":"keyDown"}}""",
        )
    }

    @Test
    fun `media commands report a rejection`() {
        val media = tv.paired.media
        for (command in listOf(media::playPause, media::fastForward, media::rewind)) {
            tv.replies(400, "")
            assertThrows(FireTvRejectedException::class.java) { command() }
        }
    }
}
