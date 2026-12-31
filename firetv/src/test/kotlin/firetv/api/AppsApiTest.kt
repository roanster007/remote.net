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
    fun `the known apps are those in the spec, in its order, and launch by package name`() {
        val documented = listOf(
            "com.netflix.ninja", "in.startv.hotstar", "com.zee5.amazon", "tv.airtel.xstream.tvapp",
            "com.suntv.sunnxt", "com.amazon.firetv.youtube", "com.spotify.tv.android", "com.amazon.avod",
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
