package dev.tiltcontroller

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.tiltcontroller.transport.LinkStatus
import dev.tiltcontroller.transport.PcEndpoint

@Composable
internal fun PcConnectionDialog(
    initial: PcEndpoint,
    status: LinkStatus,
    canDisconnect: Boolean,
    searching: Boolean,
    discovered: List<String>,
    searchedPort: Int?,
    onSearch: (Int) -> Unit,
    onConnect: (PcEndpoint) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    var address by rememberSaveable { mutableStateOf(initial.address) }
    var portText by rememberSaveable { mutableStateOf(initial.port.toString()) }
    var wired by rememberSaveable { mutableStateOf(initial.wired) }
    val port = portText.toIntOrNull()?.takeIf { it in 1..65535 }
    val endpoint = port?.let { PcEndpoint(address.trim(), it, wired) }
        ?.takeIf { runCatching(it::socketAddress).isSuccess }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PC connection") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !wired, onClick = { wired = false }, label = { Text("Wi-Fi") })
                    FilterChip(selected = wired, onClick = { wired = true }, label = { Text("USB") })
                }
                if (wired) {
                    Text("Connect the USB cable and run adb reverse on the PC.")
                } else {
                    OutlinedTextField(
                        value = address,
                        onValueChange = { if (it.length <= 15) address = it },
                        label = { Text("PC IPv4 address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                }
                OutlinedTextField(
                    value = portText,
                    onValueChange = { if (it.length <= 5 && it.all { char -> char in '0'..'9' }) portText = it },
                    label = { Text("Port") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (!wired) {
                    TextButton(onClick = { port?.let(onSearch) }, enabled = port != null && !searching) {
                        Text(if (searching) "Looking for PCs…" else "Find PC")
                    }
                    if (!searching && port != null && searchedPort == port) {
                        if (discovered.isEmpty()) Text("No PC found. Enter your PC's Wi-Fi address.")
                        discovered.forEach { found ->
                            TextButton(onClick = { address = found }) { Text(found) }
                        }
                    }
                }
                when (status) {
                    LinkStatus.OFFLINE -> {}
                    LinkStatus.CONNECTING -> Text("Waiting for the Windows receiver…")
                    LinkStatus.CONNECTED -> Text("Windows receiver is responding. Close to play.")
                    LinkStatus.WAITING, LinkStatus.FAILED ->
                        Text("PC isn't responding. Check that the receiver is running and the address or USB setup matches.")
                }
                if (canDisconnect) TextButton(onClick = onDisconnect) { Text("Disconnect") }
            }
        },
        confirmButton = {
            Button(onClick = { endpoint?.let(onConnect) }, enabled = endpoint != null) { Text("Connect") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
