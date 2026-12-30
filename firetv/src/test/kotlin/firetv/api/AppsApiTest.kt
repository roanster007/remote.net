package firetv.api

import firetv.FakeTv
import firetv.FireTvRejectedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsApiTest {
    private val tv = FakeTv()

    @Test
    fun `launch puts the package name in the path`() {
        tv.paired.apps.launch("com.netflix.ninja")
        tv.assertCommand("/v1/FireTV/app/com.netflix.ninja", json = null)
    }

    @Test
    fun `each known app is launched by the package name in the spec`() {
        val documented = listOf(
            "in.startv.hotstar", "com.amazon.firetv.youtube", "com.netflix.ninja", "com.spotify.tv.android",
            "tv.airtel.xstream.tvapp", "com.amazon.avod",
        )
        assertEquals(documented.size, FireTvApp.entries.size)
        for ((app, packageName) in FireTvApp.entries.zip(documented)) {
            val tv = FakeTv()
            tv.paired.apps.launch(app)
            tv.assertCommand("/v1/FireTV/app/$packageName", json = null)
        }
    }

    @Test
    fun `launch reports a rejection`() {
        tv.replies(404, "")
        assertThrows(FireTvRejectedException::class.java) { tv.paired.apps.launch("com.not.installed") }
    }

    @Test
    fun `launch refuses names that would change the URL`() {
        for (name in listOf("", "netflix", "com.a/../../keyboard", "com.a?x=1", "com.a b", "com..a")) {
            assertThrows(name, IllegalArgumentException::class.java) { tv.paired.apps.launch(name) }
        }
        assertTrue(tv.requests.isEmpty())
    }
}
