package net.remote.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.asin
import kotlin.math.sqrt
import net.remote.app.R
import remote.RemoteButton

private val GAP = 6.dp
private val SELECT_SIZE = 96.dp
private val INNER_RADIUS = SELECT_SIZE / 2 + GAP

/** A side of the pad: its direction from the centre (y points down), and its angle, clockwise from the right. */
private enum class Side(val x: Int, val y: Int, val degrees: Float) {
    UP(0, -1, 270f),
    LEFT(-1, 0, 180f),
    RIGHT(1, 0, 0f),
    DOWN(0, 1, 90f),
}

/** A ring cut into four arrow keys, with Select in the middle. */
@Composable
internal fun DirectionPad(diameter: Dp, onPress: (RemoteButton) -> Unit) {
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        ArrowKey(Side.UP, diameter, R.drawable.ic_up, R.string.key_up) { onPress(RemoteButton.UP) }
        ArrowKey(Side.LEFT, diameter, R.drawable.ic_left, R.string.key_left) { onPress(RemoteButton.LEFT) }
        ArrowKey(Side.RIGHT, diameter, R.drawable.ic_right, R.string.key_right) { onPress(RemoteButton.RIGHT) }
        ArrowKey(Side.DOWN, diameter, R.drawable.ic_down, R.string.key_down) { onPress(RemoteButton.DOWN) }
        FilledIconButton(
            onClick = vibrating { onPress(RemoteButton.SELECT) },
            modifier = Modifier.size(SELECT_SIZE),
            shape = CircleShape,
        ) {
            Text(stringResource(R.string.key_select), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun BoxScope.ArrowKey(
    side: Side,
    diameter: Dp,
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onClick: () -> Unit,
) {
    // Just large enough for the sector, so that screen readers do not see four keys covering the whole pad.
    val length = diameter / sqrt(2f)
    val depth = diameter / 2 - INNER_RADIUS / sqrt(2f)
    Surface(
        onClick = vibrating(onClick),
        modifier = Modifier
            .align(BiasAlignment(side.x.toFloat(), side.y.toFloat()))
            .size(width = if (side.x == 0) length else depth, height = if (side.x == 0) depth else length)
            .semantics { role = Role.Button },
        // The shape also limits where a tap counts, so the overlapping corners do not steal each other's taps.
        shape = SectorShape(side, diameter),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // The sector is widest at its outer edge, so its visual middle is further out than that of its box.
            Icon(
                painterResource(icon),
                contentDescription = stringResource(label),
                Modifier.offset(x = 6.dp * side.x, y = 6.dp * side.y).size(40.dp),
            )
        }
    }
}

/** A quarter of a ring around the pad's centre, less half of [GAP] along both straight edges. */
private data class SectorShape(private val side: Side, private val diameter: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        with(density) {
            val outer = diameter.toPx() / 2
            val inner = INNER_RADIUS.toPx()
            // The key touches the outside of the pad, so the pad's centre lies one radius in from that edge.
            val centre = Offset(
                size.width / 2 - side.x * (outer - size.width / 2),
                size.height / 2 - side.y * (outer - size.height / 2),
            )
            val outerHalf = halfAngle(outer, GAP.toPx())
            val innerHalf = halfAngle(inner, GAP.toPx())
            Outline.Generic(
                Path().apply {
                    arcTo(Rect(centre, outer), side.degrees - outerHalf, 2 * outerHalf, forceMoveTo = true)
                    arcTo(Rect(centre, inner), side.degrees + innerHalf, -2 * innerHalf, forceMoveTo = false)
                    close()
                },
            )
        }

    /** Smaller near the centre, which keeps the gap equally wide along its whole length. */
    private fun halfAngle(radius: Float, gap: Float) = 45f - Math.toDegrees(asin(gap / 2 / radius).toDouble()).toFloat()
}
