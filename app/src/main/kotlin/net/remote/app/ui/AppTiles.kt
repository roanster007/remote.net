package net.remote.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import firetv.api.FireTvApp
import net.remote.app.R

/** A row of app logos that scrolls sideways. Tapping one opens that app on the TV. */
@Composable
fun AppTiles(onLaunch: (FireTvApp) -> Unit) {
    Row(
        // The padding is inside the scrolling part, so tiles slide under the screen's edge.
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 24.dp, top = 12.dp, end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FireTvApp.entries.forEach { app -> AppTile(app, onLaunch) }
    }
}

@Composable
private fun AppTile(app: FireTvApp, onLaunch: (FireTvApp) -> Unit) = Surface(
    onClick = vibrating { onLaunch(app) },
    modifier = Modifier.size(width = 128.dp, height = 80.dp),
    shape = MaterialTheme.shapes.large,
    // Dark, because part of the Prime Video logo is nearly white.
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    Image(
        painterResource(app.logo),
        contentDescription = stringResource(app.label),
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

@get:DrawableRes
private val FireTvApp.logo: Int
    get() = when (this) {
        FireTvApp.NETFLIX -> R.drawable.netflix
        FireTvApp.HOTSTAR -> R.drawable.hotstar
        FireTvApp.ZEE5 -> R.drawable.zee5
        FireTvApp.AIRTEL_XSTREAM_PLAY -> R.drawable.airtel
        FireTvApp.SUN_NXT -> R.drawable.sunnxt
        FireTvApp.YOUTUBE -> R.drawable.youtube
        FireTvApp.SPOTIFY -> R.drawable.spotify
        FireTvApp.PRIME_VIDEO -> R.drawable.prime_video
    }

@get:StringRes
private val FireTvApp.label: Int
    get() = when (this) {
        FireTvApp.NETFLIX -> R.string.app_netflix
        FireTvApp.HOTSTAR -> R.string.app_hotstar
        FireTvApp.ZEE5 -> R.string.app_zee5
        FireTvApp.AIRTEL_XSTREAM_PLAY -> R.string.app_airtel_xstream_play
        FireTvApp.SUN_NXT -> R.string.app_sun_nxt
        FireTvApp.YOUTUBE -> R.string.app_youtube
        FireTvApp.SPOTIFY -> R.string.app_spotify
        FireTvApp.PRIME_VIDEO -> R.string.app_prime_video
    }
