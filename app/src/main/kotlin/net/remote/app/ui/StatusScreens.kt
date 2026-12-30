package net.remote.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import net.remote.app.R
import net.remote.app.connection.Problem

@Composable
fun DisconnectedScreen(problem: Problem?, onConnect: () -> Unit) = CenteredColumn {
    Text(stringResource(R.string.not_connected), style = MaterialTheme.typography.headlineSmall)
    if (problem != null) Text(stringResource(problem.message), textAlign = TextAlign.Center)
    Button(onClick = onConnect) { Text(stringResource(R.string.pair_or_connect)) }
}

/** Placeholder until the remote itself is built. */
@Composable
fun ConnectedScreen(onPairAgain: () -> Unit) = CenteredColumn {
    Text(stringResource(R.string.connected), style = MaterialTheme.typography.headlineSmall)
    TextButton(onClick = onPairAgain) { Text(stringResource(R.string.pair_again)) }
}

/** Centres its content, and scrolls when the keyboard or a small screen leaves too little room. */
@Composable
internal fun CenteredColumn(content: @Composable ColumnScope.() -> Unit) = Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
    content = content,
)

private val Problem.message: Int
    get() = when (this) {
        Problem.NO_PERMISSION -> R.string.problem_no_permission
        Problem.NO_TV_FOUND -> R.string.problem_no_tv_found
        Problem.UNREACHABLE -> R.string.problem_unreachable
        Problem.REJECTED -> R.string.problem_rejected
        Problem.OTHER -> R.string.problem_other
    }
