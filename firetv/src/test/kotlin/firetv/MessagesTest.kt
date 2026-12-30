package firetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessagesTest {
    @Test
    fun `description is read whatever the spacing or other fields`() {
        assertEquals("OK", readDescription("{\n  \"x\": {\"description\": \"no\"},\n  \"description\" : \"OK\"\n}"))
    }

    @Test
    fun `description is unescaped`() {
        assertEquals("a\"b\\n\n/é", readDescription("""{"description":"a\"b\\n\n\/\u00e9"}"""))
    }

    @Test
    fun `missing, non-string or malformed description is null`() {
        val bodies = listOf(
            "", "{}", "[]", "not json", """{"description":null}""", """{"description":{}}""", """{"description":"cut""",
        )
        for (body in bodies) assertNull(body, readDescription(body))
    }
}
