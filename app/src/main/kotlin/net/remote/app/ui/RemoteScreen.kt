package net.remote.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import net.remote.app.R
import net.remote.app.connection.Problem
import remote.RemoteButton

/** The remote control. [problem] explains why the last press failed, or is null if it worked. */
@Composable
fun RemoteScreen(problem: Problem?, onPress: (RemoteButton) -> Unit, onPairAgain: () -> Unit) {
    // A remote does not mirror in right-to-left languages: "left" must stay on the left.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        CenteredColumn {
            // Keeps its height when empty, so the buttons do not move under the user's finger.
            Text(
                text = problem?.let { stringResource(it.message) }.orEmpty(),
                modifier = Modifier.heightIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            RoundKey(RemoteButton.SLEEP, R.drawable.ic_sleep, R.string.key_sleep, onPress)
            DirectionPad(onPress)
            KeyRow {
                RoundKey(RemoteButton.BACK, R.drawable.ic_back, R.string.key_back, onPress)
                RoundKey(RemoteButton.HOME, R.drawable.ic_home, R.string.key_home, onPress)
                RoundKey(RemoteButton.MENU, R.drawable.ic_menu, R.string.key_menu, onPress)
            }
            KeyRow {
                RoundKey(RemoteButton.REWIND, R.drawable.ic_rewind, R.string.key_rewind, onPress)
                RoundKey(RemoteButton.PLAY_PAUSE, R.drawable.ic_play_pause, R.string.key_play_pause, onPress)
                RoundKey(RemoteButton.FAST_FORWARD, R.drawable.ic_fast_forward, R.string.key_fast_forward, onPress)
            }
            TextButton(onClick = onPairAgain) { Text(stringResource(R.string.pair_again)) }
        }
    }
}

/** A ring with an arrow on each side and Select in the middle. */
@Composable
private fun DirectionPad(onPress: (RemoteButton) -> Unit) {
    Box(
        Modifier.size(264.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).padding(4.dp),
    ) {
        ArrowKey(RemoteButton.UP, R.drawable.ic_up, R.string.key_up, onPress, Modifier.align(Alignment.TopCenter))
        ArrowKey(RemoteButton.LEFT, R.drawable.ic_left, R.string.key_left, onPress, Modifier.align(Alignment.CenterStart))
        ArrowKey(RemoteButton.RIGHT, R.drawable.ic_right, R.string.key_right, onPress, Modifier.align(Alignment.CenterEnd))
        ArrowKey(RemoteButton.DOWN, R.drawable.ic_down, R.string.key_down, onPress, Modifier.align(Alignment.BottomCenter))
        FilledIconButton(
            onClick = pressing(RemoteButton.SELECT, onPress),
            modifier = Modifier.align(Alignment.Center).size(96.dp),
            shape = CircleShape,
        ) {
            Text(stringResource(R.string.key_select), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ArrowKey(
    button: RemoteButton,
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onPress: (RemoteButton) -> Unit,
    modifier: Modifier,
) = IconButton(onClick = pressing(button, onPress), modifier = modifier.size(76.dp)) {
    Icon(painterResource(icon), contentDescription = stringResource(label), Modifier.size(40.dp))
}

@Composable
private fun RoundKey(
    button: RemoteButton,
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onPress: (RemoteButton) -> Unit,
) = FilledTonalIconButton(onClick = pressing(button, onPress), modifier = Modifier.size(68.dp), shape = CircleShape) {
    Icon(painterResource(icon), contentDescription = stringResource(label), Modifier.size(30.dp))
}

@Composable
private fun KeyRow(content: @Composable () -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) { content() }

/** Vibrates on each press, since the user is looking at the TV and not at the phone. */
@Composable
private fun pressing(button: RemoteButton, onPress: (RemoteButton) -> Unit): () -> Unit {
    val haptics = LocalHapticFeedback.current
    return {
        haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
        onPress(button)
    }
}
