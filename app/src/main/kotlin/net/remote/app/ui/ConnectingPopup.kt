package net.remote.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import net.remote.app.R

private const val DOTS = 3

@Composable
fun ConnectingPopup(onBack: () -> Unit) {
    Dialog(onDismissRequest = onBack, DialogProperties(dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(
                modifier = Modifier.padding(horizontal = 48.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                MovingDots()
                Text(stringResource(R.string.connecting), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Three dots that hop one after the other. */
@Composable
private fun MovingDots() {
    val progress by rememberInfiniteTransition(label = "dots").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1_200, easing = LinearEasing)),
        label = "progress",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(DOTS) { index ->
            Box(
                Modifier
                    .graphicsLayer {
                        val wave = sin((progress - index * 0.15f) * 2 * PI).toFloat()
                        translationY = -max(0f, wave) * 12.dp.toPx()
                    }
                    .size(14.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}
