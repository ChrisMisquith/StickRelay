package dev.tiltcontroller.transport

import dev.tiltcontroller.protocol.GamepadWire
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.SocketChannel

internal const val DEFAULT_PC_PORT = 5555

internal data class PcEndpoint(val address: String, val port: Int, val wired: Boolean, val pin: Int? = null) {
    fun socketAddress(): InetSocketAddress {
        val parts = if (wired) listOf("127", "0", "0", "1") else address.split('.')
        require(parts.size == 4 && parts.all { part ->
            part.length in 1..3 && part.all { it in '0'..'9' } && part.toInt() <= 255
        })
        require(port in 1..65535)
        val bytes = ByteArray(4) { parts[it].toInt().toByte() }
        return InetSocketAddress(InetAddress.getByAddress(bytes), port)
    }
}

internal interface PacketLink : Closeable {
    fun send(packet: ByteBuffer)
    fun receive(packet: ByteBuffer): Int
}

internal fun openPacketLink(endpoint: PcEndpoint): PacketLink {
    val address = endpoint.socketAddress()
    if (!endpoint.wired) {
        val channel = DatagramChannel.open()
        try {
            channel.configureBlocking(false)
            channel.connect(address)
            return UdpLink(channel)
        } catch (error: Exception) {
            channel.close()
            throw error
        }
    }
    val channel = SocketChannel.open()
    try {
        channel.socket().tcpNoDelay = true
        channel.socket().connect(address, 900)
        channel.configureBlocking(false)
        return TcpLink(channel)
    } catch (error: Exception) {
        channel.close()
        throw error
    }
}

private class UdpLink(private val channel: DatagramChannel) : PacketLink {
    override fun send(packet: ByteBuffer) {
        try {
            channel.write(packet)
        } catch (_: PortUnreachableException) {
            // UDP can outlive the Windows process. Let the next ping retry.
        }
    }

    override fun receive(packet: ByteBuffer): Int = try {
        channel.read(packet)
    } catch (_: PortUnreachableException) {
        0
    }

    override fun close() = channel.close()
}

private class TcpLink(private val channel: SocketChannel) : PacketLink {
    private val outgoing = ByteBuffer.allocate(1 + GamepadWire.STATE_SIZE).apply { limit(0) }
    private val incoming = ByteBuffer.allocate(GamepadWire.STATE_SIZE).apply { limit(0) }
    private val header = ByteBuffer.allocate(1)

    override fun send(packet: ByteBuffer) {
        if (outgoing.hasRemaining()) {
            channel.write(outgoing)
            if (outgoing.hasRemaining()) throw IOException("USB stopped accepting controller updates")
        }
        outgoing.clear()
        outgoing.put(packet.remaining().toByte()).put(packet).flip()
        channel.write(outgoing)
    }

    override fun receive(packet: ByteBuffer): Int {
        if (!incoming.hasRemaining()) {
            if (channel.read(header) < 0) throw EOFException()
            if (header.hasRemaining()) return 0
            val size = header.get(0).toInt() and 0xff
            if (size != GamepadWire.TIMESTAMP_SIZE && size != GamepadWire.RUMBLE_SIZE) {
                throw IOException("Invalid USB packet length")
            }
            header.clear()
            incoming.clear().limit(size)
        }
        if (channel.read(incoming) < 0) throw EOFException()
        if (incoming.hasRemaining()) return 0
        val size = incoming.position()
        incoming.flip()
        packet.put(incoming)
        return size
    }

    override fun close() = channel.close()
}
