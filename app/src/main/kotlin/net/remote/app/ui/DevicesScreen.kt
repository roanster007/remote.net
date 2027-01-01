package net.remote.app.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import net.remote.app.R
import net.remote.app.connection.Devices
import net.remote.app.connection.Problem
import remote.MacAddress

/** Asks for the MAC addresses of both devices, starting from [saved]. Either may be left empty. */
@Composable
fun DevicesScreen(
    saved: Devices,
    canCancel: Boolean,
    problem: Problem?,
    onSave: (Devices) -> Unit,
    onBack: () -> Unit,
) {
    var fireTv by rememberSaveable { mutableStateOf(saved.fireTv?.toString().orEmpty()) }
    var tv by rememberSaveable { mutableStateOf(saved.tv?.toString().orEmpty()) }

    BackHandler(onBack = onBack)

    CenteredColumn {
        Text(stringResource(R.string.devices_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.devices_instructions), textAlign = TextAlign.Center)
        MacField(fireTv, { fireTv = it }, R.string.fire_tv_mac, ImeAction.Next)
        MacField(tv, { tv = it }, R.string.tv_mac, ImeAction.Done)
        if (problem != null) {
            Text(stringResource(problem.message), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
        Button(
            onClick = { onSave(Devices(MacAddress.parse(fireTv), MacAddress.parse(tv))) },
            modifier = Modifier.fillMaxWidth(),
            // Otherwise a mistyped address would be saved as an empty one.
            enabled = isValid(fireTv) && isValid(tv),
        ) {
            Text(stringResource(R.string.save))
        }
        if (canCancel) TextButton(onClick = onBack) { Text(stringResource(R.string.cancel)) }
    }
}

private fun isValid(text: String) = text.isBlank() || MacAddress.parse(text) != null

@Composable
private fun MacField(text: String, onChange: (String) -> Unit, @StringRes label: Int, imeAction: ImeAction) =
    OutlinedTextField(
        value = text,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        supportingText = { Text(stringResource(if (isValid(text)) R.string.mac_optional else R.string.mac_invalid)) },
        isError = !isValid(text),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = imeAction,
        ),
    )
