package net.remote.app.ui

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** A row of app logos that scrolls sideways. Tapping one passes its package name to [onLaunch]. */
@Composable
fun AppTiles(onLaunch: (String) -> Unit) {
    val resources = LocalResources.current
    val tiles = remember(resources) { resources.readAppTiles() }
    Row(
        // The padding is inside the scrolling part, so tiles slide under the screen's edge.
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 24.dp, top = 12.dp, end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        tiles.forEach { tile -> AppTile(tile, onLaunch) }
    }
}

@Composable
private fun AppTile(tile: AppTile, onLaunch: (String) -> Unit) = Surface(
    onClick = vibrating { onLaunch(tile.packageName) },
    modifier = Modifier.size(width = 128.dp, height = 80.dp),
    shape = MaterialTheme.shapes.large,
    // Dark, because part of the Prime Video logo is nearly white.
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    Image(
        painterResource(tile.logo),
        contentDescription = tile.name,
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
    )
}
