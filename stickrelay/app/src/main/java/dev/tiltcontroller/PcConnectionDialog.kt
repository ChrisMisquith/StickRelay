package dev.tiltcontroller

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.tiltcontroller.transport.LinkStatus
import dev.tiltcontroller.transport.PcEndpoint
import dev.tiltcontroller.transport.androidAddress
import dev.tiltcontroller.transport.discoverPcs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun PcConnectionDialog(
    initial: PcEndpoint,
    status: LinkStatus,
    canDisconnect: Boolean,
    usbAttached: Boolean,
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
    var advanced by rememberSaveable { mutableStateOf(false) }
    var confirmed by remember(pairingCode) { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    val port = portText.toIntOrNull()?.takeIf { it in 1..65535 }
    val verifying = status == LinkStatus.VERIFY
    val connected = status == LinkStatus.CONNECTED
    val wifiAction = if (controllerId == null) "Pair" else "Connect"
    val title = when (status) {
        LinkStatus.CONNECTED -> if (initial.wired) "USB connected" else "Wi-Fi connected"
        LinkStatus.REVOKED -> "Pair again"
        LinkStatus.VERIFY -> "Compare codes"
        LinkStatus.BUSY -> "PC already in use"
        LinkStatus.CONNECTING -> "Connecting…"
        LinkStatus.WAITING -> if (initial.wired) "Waiting for USB" else "Looking for PC"
        LinkStatus.FAILED -> "Connection failed"
        LinkStatus.OFFLINE -> "Connect to PC"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (status) {
                    LinkStatus.VERIFY -> {
                        Text("Choose Review pair on Windows. Confirm only if both codes match.")
                        Text(pairingCode.orEmpty(), style = MaterialTheme.typography.titleLarge)
                    }
                    LinkStatus.REVOKED, LinkStatus.FAILED ->
                        Text("Open Advanced, forget this PC and pair again. Check the trusted controller list on Windows.")
                    LinkStatus.BUSY -> Text("Another controller is playing. Disconnect it and retry.")
                    LinkStatus.WAITING -> if (initial.wired) {
                        Text("Use a data cable and approve USB debugging on your trusted PC. Check USB setup in StickRelay on Windows.")
                    } else {
                        Text("Check the Wi-Fi network and receiver. Use Allow Wi-Fi, Allow device or Fix Wi-Fi if shown on Windows.")
                    }
                    LinkStatus.CONNECTING -> Text("Waiting for the Windows receiver…")
                    LinkStatus.CONNECTED -> Text("Ready to play.")
                    LinkStatus.OFFLINE -> if (canDisconnect && initial.wired) {
                        Text("Reconnect the USB cable to resume, or choose Wi-Fi.")
                    }
                }
                if (!verifying) {
                    if (!advanced && (!connected || initial.wired) && status != LinkStatus.CONNECTING && port != null) {
                        NearbyPcs(port, initial.address, wifiAction) { onConnect(PcEndpoint(it, port, false)) }
                    }
                    if (!initial.wired || status == LinkStatus.OFFLINE || (advanced && port != initial.port)) {
                        OutlinedButton(
                            onClick = { port?.let { onConnect(initial.copy(port = it, wired = true)) } },
                            enabled = port != null,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (usbAttached) "Use USB • Cable detected" else "Use USB") }
                    }
                    TextButton(onClick = {
                        if (advanced && port == null) portText = initial.port.toString()
                        advanced = !advanced
                        forgetting = false
                    }) {
                        Text(if (advanced) "Hide advanced" else "Advanced")
                    }
                    if (advanced) {
                        var local by remember { mutableStateOf<String?>(null) }
                        LaunchedEffect(Unit) {
                            local = withContext(Dispatchers.IO) { runCatching { androidAddress() }.getOrNull() }
                        }
                        local?.let { Text("Android IP • $it") }
                        OutlinedTextField(
                            value = address, onValueChange = { if (it.length <= 15) address = it },
                            label = { Text("PC IPv4 address") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        )
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { if (it.length <= 5 && it.all { ch -> ch in '0'..'9' }) portText = it },
                            label = { Text("Port") }, singleLine = true, isError = port == null,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        val manual = port?.let { wifiEndpoint(address, it) }
                        OutlinedButton(onClick = { manual?.let(onConnect) }, enabled = manual != null) {
                            Text("$wifiAction to this address")
                        }
                        if (controllerId != null) {
                            Text("Controller ID • $controllerId")
                            TextButton(onClick = {
                                if (forgetting) onForget()
                                forgetting = !forgetting
                            }) { Text(if (forgetting) "Confirm forget PC" else "Forget PC") }
                        }
                    }
                }
                if (canDisconnect) TextButton(onClick = onDisconnect) { Text("Disconnect") }
            }
        },
        confirmButton = {
            if (verifying && pairingCode != null) {
                Button(onClick = { onConfirm(pairingCode); confirmed = true }, enabled = !confirmed) {
                    Text(if (confirmed) "Waiting for PC…" else "Codes match")
                }
            } else if (connected) {
                Button(onClick = onDismiss) { Text("Play") }
            }
        },
        dismissButton = { if (!connected) TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun NearbyPcs(port: Int, saved: String, action: String, connect: (String) -> Unit) {
    var found by remember(port) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(port) {
        while (true) {
            found = withContext(Dispatchers.IO) { runCatching { discoverPcs(port) }.getOrDefault(emptyList()) }
            delay(4_000)
        }
    }
    val results = found.orEmpty()
    if (found == null) Text("Looking for nearby PCs…")
    else if (results.isEmpty()) {
        Text("Still searching. Open StickRelay on the same Wi-Fi. For manual setup or your Android IP, tap Advanced.")
    }
    // Addresses are hints only. The transport still verifies the PC key or requests a code.
    for (ip in results) {
        Button(onClick = { connect(ip) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (results.size == 1) "$action via Wi-Fi" else "$action • $ip")
        }
    }
    if (found != null && results.isEmpty() && wifiEndpoint(saved, port) != null) {
        TextButton(onClick = { connect(saved) }) { Text("$action • Last address ($saved)") }
    }
}


private fun wifiEndpoint(address: String, port: Int): PcEndpoint? =
    PcEndpoint(address.trim(), port, false).takeIf { runCatching(it::socketAddress).isSuccess }
