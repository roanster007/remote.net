package net.remote.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import firetv.api.FireTvApp
import net.remote.app.R
import net.remote.app.connection.Problem
import remote.RemoteButton

/** Lines the outer keys of each row up with the edges of the direction pad. */
private val ROWS_WIDTH = 264.dp

/** The remote control. [problem] explains why the last press failed, or is null if it worked. */
@Composable
fun RemoteScreen(
    problem: Problem?,
    onLaunch: (FireTvApp) -> Unit,
    onPress: (RemoteButton) -> Unit,
    onChangeVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onOpenKeyboard: () -> Unit,
    onPairAgain: () -> Unit,
) {
    // A remote does not mirror in right-to-left languages: "left" must stay on the left.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column {
            AppTiles(onLaunch)
            ProblemMessage(problem)
            RemoteKeys(onPress, onChangeVolume, onToggleMute, onOpenKeyboard, onPairAgain)
        }
    }
}

/** Also the gap between the tiles and the keys, which must not move when a message appears. */
@Composable
private fun ProblemMessage(problem: Problem?) = Text(
    text = problem?.let { stringResource(it.message) }.orEmpty(),
    modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 24.dp)
        .heightIn(min = 48.dp)
        .wrapContentHeight()
        .semantics { liveRegion = LiveRegionMode.Polite },
    color = MaterialTheme.colorScheme.error,
    textAlign = TextAlign.Center,
)

@Composable
private fun RemoteKeys(
    onPress: (RemoteButton) -> Unit,
    onChangeVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onOpenKeyboard: () -> Unit,
    onPairAgain: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KeyRow {
            RoundKey(R.drawable.ic_sleep, R.string.key_sleep) { onPress(RemoteButton.SLEEP) }
            VolumeKey(onUp = { onChangeVolume(1) }, onDown = { onChangeVolume(-1) })
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundKey(R.drawable.ic_keyboard, R.string.key_keyboard, onOpenKeyboard)
                RoundKey(R.drawable.ic_mute, R.string.key_mute, onToggleMute)
            }
        }
        DirectionPad(onPress)
        KeyRow {
            RoundKey(R.drawable.ic_back, R.string.key_back) { onPress(RemoteButton.BACK) }
            RoundKey(R.drawable.ic_home, R.string.key_home) { onPress(RemoteButton.HOME) }
            RoundKey(R.drawable.ic_menu, R.string.key_menu) { onPress(RemoteButton.MENU) }
        }
        KeyRow {
            RoundKey(R.drawable.ic_rewind, R.string.key_rewind) { onPress(RemoteButton.REWIND) }
            RoundKey(R.drawable.ic_play_pause, R.string.key_play_pause) { onPress(RemoteButton.PLAY_PAUSE) }
            RoundKey(R.drawable.ic_fast_forward, R.string.key_fast_forward) { onPress(RemoteButton.FAST_FORWARD) }
        }
        TextButton(onClick = onPairAgain) { Text(stringResource(R.string.pair_again)) }
    }
}

/** A ring with an arrow on each side and Select in the middle. */
@Composable
private fun DirectionPad(onPress: (RemoteButton) -> Unit) {
    Box(
        Modifier.size(ROWS_WIDTH).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).padding(4.dp),
    ) {
        ArrowKey(R.drawable.ic_up, R.string.key_up, Modifier.align(Alignment.TopCenter)) { onPress(RemoteButton.UP) }
        ArrowKey(R.drawable.ic_left, R.string.key_left, Modifier.align(Alignment.CenterStart)) { onPress(RemoteButton.LEFT) }
        ArrowKey(R.drawable.ic_right, R.string.key_right, Modifier.align(Alignment.CenterEnd)) { onPress(RemoteButton.RIGHT) }
        ArrowKey(R.drawable.ic_down, R.string.key_down, Modifier.align(Alignment.BottomCenter)) { onPress(RemoteButton.DOWN) }
        FilledIconButton(
            onClick = vibrating { onPress(RemoteButton.SELECT) },
            modifier = Modifier.align(Alignment.Center).size(96.dp),
            shape = CircleShape,
        ) {
            Text(stringResource(R.string.key_select), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ArrowKey(@DrawableRes icon: Int, @StringRes label: Int, modifier: Modifier, onClick: () -> Unit) =
    IconButton(onClick = vibrating(onClick), modifier = modifier.size(76.dp)) {
        Icon(painterResource(icon), contentDescription = stringResource(label), Modifier.size(40.dp))
    }

@Composable
private fun RoundKey(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) =
    FilledTonalIconButton(onClick = vibrating(onClick), modifier = Modifier.size(68.dp), shape = CircleShape) {
        Icon(painterResource(icon), contentDescription = stringResource(label), Modifier.size(30.dp))
    }

/** One upright pill with + above −. */
@Composable
private fun VolumeKey(onUp: () -> Unit, onDown: () -> Unit) =
    Column(Modifier.background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)) {
        VolumeHalf(R.drawable.ic_volume_up, R.string.key_volume_up, onUp)
        VolumeHalf(R.drawable.ic_volume_down, R.string.key_volume_down, onDown)
    }

@Composable
private fun VolumeHalf(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) =
    IconButton(onClick = vibrating(onClick), modifier = Modifier.size(width = 68.dp, height = 66.dp)) {
        Icon(
            painterResource(icon),
            contentDescription = stringResource(label),
            modifier = Modifier.size(30.dp),
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }

@Composable
private fun KeyRow(content: @Composable () -> Unit) =
    Row(
        Modifier.width(ROWS_WIDTH),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }

/** Vibrates on each press, since the user is looking at the TV and not at the phone. */
@Composable
internal fun vibrating(onClick: () -> Unit): () -> Unit {
    val haptics = LocalHapticFeedback.current
    return {
        haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
        onClick()
    }
}
