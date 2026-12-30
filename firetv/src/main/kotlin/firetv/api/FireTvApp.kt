package firetv.api

/** The apps listed in openapi.yaml, by their package names on Fire TV. */
public enum class FireTvApp(public val packageName: String) {
    HOTSTAR("in.startv.hotstar"),
    YOUTUBE("com.amazon.firetv.youtube"),
    NETFLIX("com.netflix.ninja"),
    SPOTIFY("com.spotify.tv.android"),
    AIRTEL_XSTREAM_PLAY("tv.airtel.xstream.tvapp"),
    PRIME_VIDEO("com.amazon.avod"),
}
