package firetv.api

import firetv.FakeTv
import firetv.FireTvRejectedException
import org.junit.Assert.assertThrows
import org.junit.Test

class TextApiTest {
    private val tv = FakeTv()

    @Test
    fun `send posts the escaped text on its own connection`() {
        tv.paired.text.send("say \"hi\" \\ é")
        tv.assertCommand("/v1/FireTV/keyboard", """{"text":"say \"hi\" \\ é"}""", keepAlive = false)
    }

    @Test
    fun `send reports a rejection`() {
        tv.replies(400, "")
        assertThrows(FireTvRejectedException::class.java) { tv.paired.text.send("x") }
    }
}
