package firetv.api

/** The apps listed in openapi.yaml, by their package names on Fire TV. The app shows its tiles in this order. */
public enum class FireTvApp(public val packageName: String) {
    NETFLIX("com.netflix.ninja"),
    HOTSTAR("in.startv.hotstar"),
    ZEE5("com.zee5.amazon"),
    AIRTEL_XSTREAM_PLAY("tv.airtel.xstream.tvapp"),
    SUN_NXT("com.suntv.sunnxt"),
    YOUTUBE("com.amazon.firetv.youtube"),
    SPOTIFY("com.spotify.tv.android"),
    PRIME_VIDEO("com.amazon.avod"),
}
