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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
    localAddress: String?,
    searchedPort: Int?,
    onSearch: (Int) -> Unit,
    onConnect: (PcEndpoint) -> Unit,
    pairingCode: String?,
    controllerId: String?,
    onConfirm: (String) -> Unit,
    onForget: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    var address by rememberSaveable(initial.address) { mutableStateOf(initial.address) }
    var portText by rememberSaveable { mutableStateOf(initial.port.toString()) }
    var wired by rememberSaveable { mutableStateOf(initial.wired) }
    var confirmed by remember(pairingCode) { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(initial.port != 5555) }
    val port = portText.toIntOrNull()?.takeIf { it in 1..65535 }
    LaunchedEffect(wired) {
        if (!wired && !searching && port != null) onSearch(port)
    }
    LaunchedEffect(discovered, searching, wired) {
        if (!wired && !searching && searchedPort == port && discovered.size == 1 && address.isBlank()) {
            address = discovered.first()
        }
    }
    val endpoint = port?.let { PcEndpoint(address.trim(), it, wired) }
        ?.takeIf { runCatching(it::socketAddress).isSuccess }

    val current = if (initial == endpoint) status else LinkStatus.OFFLINE
    val connected = current == LinkStatus.CONNECTED
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(when (current) {
                LinkStatus.CONNECTED -> if (wired) "USB connected" else "Wi-Fi connected"
                LinkStatus.REVOKED -> "Pair again"
                LinkStatus.VERIFY -> "Compare codes"
                LinkStatus.BUSY -> "PC already in use"
                LinkStatus.CONNECTING -> "Connecting…"
                LinkStatus.WAITING, LinkStatus.FAILED -> if (wired) "Waiting for USB" else "PC not responding"
                LinkStatus.OFFLINE -> "PC connection"
            })
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceStrip(listOf(false, true), wired, { if (it) "USB" else "Wi-Fi" }) { wired = it }
                    if (!wired) {
                        TextButton(onClick = { port?.let(onSearch) }, enabled = port != null && !searching) {
                            Text(if (searching) "Scanning…" else "Find PC")
                        }
                    }
                }
                if (wired) {
                    Text("On Windows, click Set up USB. Connect a data cable, enable USB debugging and approve this PC on your unlocked phone.")
                } else {
                    OutlinedTextField(
                        value = address,
                        onValueChange = { if (it.length <= 15) address = it },
                        label = { Text("PC IPv4 address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    if (localAddress != null && !connected) Text("Android IP • $localAddress")
                    if (controllerId != null) {
                        Text("Controller ID • $controllerId")
                        TextButton(onClick = {
                            if (forgetting) onForget()
                            forgetting = !forgetting
                        }) { Text(if (forgetting) "Confirm forget PC" else "Forget PC") }
                    } else if (current == LinkStatus.OFFLINE) {
                        Text("Pair once with the updated Windows receiver. Future connections are automatic.")
                    }
                }
                if (advanced) OutlinedTextField(
                    value = portText,
                    onValueChange = { if (it.length <= 5 && it.all { char -> char in '0'..'9' }) portText = it },
                    label = { Text("Port") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (!wired) {
                    if (!connected && current != LinkStatus.VERIFY && !searching && port != null && searchedPort == port) {
                        if (discovered.isEmpty() && address.isBlank()) Text("No PC found. Check Wi-Fi setup in StickRelay on Windows, then enter the PC address.")
                        discovered.forEach { found ->
                            TextButton(onClick = { address = found }) { Text(found) }
                        }
                    }
                }
                TextButton(onClick = { advanced = !advanced }) {
                    Text(if (advanced) "Hide port" else "Port $portText")
                }
                when (current) {
                    LinkStatus.OFFLINE -> {}
                    LinkStatus.CONNECTING -> Text("Waiting for the Windows receiver…")
                    LinkStatus.CONNECTED -> Text("Windows receiver is responding. Close to play.")
                    LinkStatus.REVOKED -> Text("PC no longer trusts this controller or its list is full. Forget PC and pair again.")
                    LinkStatus.VERIFY -> Column {
                        Text("Choose Review pair on Windows. Confirm only if both codes match.")
                        Text(pairingCode.orEmpty(), style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                    }
                    LinkStatus.BUSY -> Text("Another controller is playing. Disconnect it and retry.")
                    LinkStatus.FAILED -> Text("Could not access the saved key. Forget the PC and pair again.")
                    LinkStatus.WAITING -> Text(
                        if (wired) "Check Set up USB on the PC. Retrying automatically."
                        else "Retrying. Check the PC address and Wi-Fi network. On Windows, use Allow Wi-Fi, Allow device or Fix Wi-Fi if shown.",
                    )
                }
                if (canDisconnect) TextButton(onClick = onDisconnect) { Text("Disconnect") }
            }
        },
        confirmButton = {
            if (current == LinkStatus.VERIFY && pairingCode != null) {
                Button(onClick = { onConfirm(pairingCode); confirmed = true }, enabled = !confirmed) {
                    Text(if (confirmed) "Waiting for PC…" else "Codes match")
                }
            } else {
                Button(
                    onClick = { if (connected) onDismiss() else endpoint?.let(onConnect) },
                    enabled = endpoint != null && current != LinkStatus.CONNECTING,
                ) { Text(if (connected) "Play" else if (!wired && controllerId == null) "Pair" else "Connect") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
