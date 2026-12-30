package net.remote.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import net.remote.app.R

private const val PIN_LENGTH = 4

/** Asks for the PIN shown on the TV. With [wrongPin], also asks whether to try again with a new one. */
@Composable
fun PairingScreen(verifying: Boolean, wrongPin: Boolean, actions: ConnectionActions) {
    var pin by rememberSaveable { mutableStateOf("") }
    val complete = pin.length == PIN_LENGTH
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(onBack = actions.back)

    CenteredColumn {
        Text(stringResource(R.string.pairing_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.pairing_instructions), textAlign = TextAlign.Center)
        OutlinedTextField(
            value = pin,
            // ASCII digits only: isDigit() would also accept digits that the TV does not.
            onValueChange = { text -> pin = text.filter { it in '0'..'9' }.take(PIN_LENGTH) },
            modifier = Modifier.focusRequester(focus),
            label = { Text(stringResource(R.string.pin)) },
            readOnly = verifying,
            singleLine = true,
            textStyle = MaterialTheme.typography.headlineMedium.copy(
                letterSpacing = 12.sp,
                textAlign = TextAlign.Center,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (complete && !verifying) actions.submitPin(pin) }),
        )
        Button(
            onClick = { actions.submitPin(pin) },
            modifier = Modifier.fillMaxWidth(),
            enabled = complete && !verifying,
        ) {
            Text(stringResource(if (verifying) R.string.checking_pin else R.string.pair))
        }
        TextButton(onClick = actions.cancel) { Text(stringResource(R.string.cancel)) }
    }

    if (wrongPin) {
        AlertDialog(
            onDismissRequest = actions.back,
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text(stringResource(R.string.wrong_pin_title)) },
            text = { Text(stringResource(R.string.wrong_pin_message)) },
            confirmButton = {
                TextButton(onClick = actions.requestPin) { Text(stringResource(R.string.try_again)) }
            },
            dismissButton = { TextButton(onClick = actions.cancel) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
