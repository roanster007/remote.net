package net.remote.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import net.remote.app.R
import net.remote.app.connection.Problem

/** Types text with the phone's keyboard, shows it, and sends it to the TV as a whole. */
@Composable
fun KeyboardScreen(sending: Boolean, problem: Problem?, onSubmit: (String) -> Unit, onBack: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    // Not isNotBlank(): a single space is something the user may want to type.
    val canSubmit = text.isNotEmpty() && !sending
    val focus = remember { FocusRequester() }

    // Focusing the text box opens the keyboard.
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(onBack = onBack)

    Box {
        CenteredColumn {
            Text(stringResource(R.string.keyboard_title), style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text(stringResource(R.string.keyboard_text)) },
                readOnly = sending,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSubmit) onSubmit(text) }),
            )
            if (problem != null) {
                Text(
                    stringResource(problem.message),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            Button(onClick = { onSubmit(text) }, modifier = Modifier.fillMaxWidth(), enabled = canSubmit) {
                Text(stringResource(if (sending) R.string.sending else R.string.submit))
            }
        }
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.back_to_remote))
        }
    }
}
