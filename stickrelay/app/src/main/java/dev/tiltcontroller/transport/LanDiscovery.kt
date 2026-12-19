package dev.tiltcontroller.transport

import dev.tiltcontroller.protocol.GamepadWire
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.security.SecureRandom

internal fun discoverPcs(port: Int): List<String> {
    require(port in 1..65535)
    DatagramSocket().use { socket ->
        socket.broadcast = true
        socket.soTimeout = 100
        val nonce = SecureRandom().nextLong().toULong()
        val ping = ByteArray(GamepadWire.TIMESTAMP_SIZE)
        GamepadWire.writePing(nonce, ping)
        ping[0] = 7 // Discovery never authorizes input.
        val targets = mutableSetOf(InetAddress.getByName("255.255.255.255"))
        NetworkInterface.getNetworkInterfaces()?.iterator()?.forEach { network ->
            network.interfaceAddresses.mapNotNullTo(targets) { it.broadcast }
        }
        for (target in targets) {
            try {
                socket.send(DatagramPacket(ping, ping.size, target, port))
            } catch (_: IOException) {
                // The device may be on Wi-Fi and a VPN, with only one route for broadcasts.
            }
        }
        val result = linkedSetOf<String>()
        val reply = DatagramPacket(ByteArray(64), 64)
        val deadline = System.nanoTime() + 900_000_000
        while (System.nanoTime() - deadline < 0 && result.size < 8) {
            try {
                reply.length = reply.data.size
                socket.receive(reply)
                val address = reply.address
                if (address is Inet4Address && reply.port == port &&
                    GamepadWire.matchesPong(reply.data, reply.length, nonce)
                ) {
                    address.hostAddress?.let(result::add)
                }
            } catch (_: SocketTimeoutException) {
                // Keep collecting replies until the discovery window closes.
            }
        }
        return result.toList()
    }
}
