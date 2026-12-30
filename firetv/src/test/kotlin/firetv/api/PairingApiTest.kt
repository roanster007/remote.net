package firetv.api

import firetv.FakeTv
import firetv.FireTvRejectedException
import firetv.FireTvWrongPinException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingApiTest {
    private val tv = FakeTv()

    private fun assertUnpairedRequest(path: String, json: String) {
        val request = tv.requests.single()
        assertEquals("https://192.168.1.40:8080$path", request.url)
        assertEquals(json, request.json)
        assertEquals("0987654321", request.headers["X-Api-Key"])
        assertFalse("X-Client-Token" in request.headers)
        assertFalse(request.keepAlive)
    }

    @Test
    fun `displayPin sends the escaped name with only the API key`() {
        tv.unpaired.pairing.displayPin("Jo \"TV\"")
        assertUnpairedRequest("/v1/FireTV/pin/display", """{"friendlyName":"Jo \"TV\""}""")
    }

    @Test
    fun `displayPin reports a rejection`() {
        tv.replies(500, "")
        assertThrows(FireTvRejectedException::class.java) { tv.unpaired.pairing.displayPin("Jo") }
    }

    @Test
    fun `displayPin refuses a blank name`() {
        assertThrows(IllegalArgumentException::class.java) { tv.unpaired.pairing.displayPin(" ") }
        assertTrue(tv.requests.isEmpty())
    }

    @Test
    fun `verifyPin sends the PIN as a string and returns the token`() {
        tv.replies(200, """{"description":"Wj9PP8I"}""")

        assertEquals("Wj9PP8I", tv.unpaired.pairing.verifyPin("0042"))
        assertUnpairedRequest("/v1/FireTV/pin/verify", """{"pin":"0042"}""")
    }

    @Test
    fun `verifyPin reports a wrong PIN, which the TV answers with 200 and no token`() {
        tv.replies(200, "{\n  \"description\": \"\"\n}")

        assertThrows(FireTvWrongPinException::class.java) { tv.unpaired.pairing.verifyPin("1234") }
        assertEquals(1, tv.requests.size)
    }

    @Test
    fun `verifyPin does not blame the PIN for other failures`() {
        val apiKeyError = """{"description":"Request unauthorized, contains invalid api key"}"""
        for ((status, body) in listOf(200 to "", 200 to "{}", 500 to "", 403 to apiKeyError)) {
            tv.replies(status, body)
            val error = assertThrows(FireTvRejectedException::class.java) { tv.unpaired.pairing.verifyPin("1234") }
            assertFalse("$status $body", error is FireTvWrongPinException)
        }
    }

    @Test
    fun `verifyPin refuses anything but four digits`() {
        for (pin in listOf("", "123", "12345", "12a4", "１２３４")) {
            assertThrows(pin, IllegalArgumentException::class.java) { tv.unpaired.pairing.verifyPin(pin) }
        }
        assertTrue(tv.requests.isEmpty())
    }
}
