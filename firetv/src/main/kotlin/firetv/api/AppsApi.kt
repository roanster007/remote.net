package firetv.api

import firetv.FireTvConnection

/** Launches installed apps. */
public class AppsApi internal constructor(private val connection: FireTvConnection) {

    public fun launch(app: FireTvApp): Unit = launch(app.packageName)

    /** Launches an app by its Android package name, such as `com.netflix.ninja`. */
    public fun launch(packageName: String) {
        // Part of the URL path, so only accept what a package name can contain.
        require(PACKAGE.matches(packageName)) { "Not an Android package name: $packageName" }
        connection.command("/v1/FireTV/app/$packageName")
    }

    private companion object {
        val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    }
}
