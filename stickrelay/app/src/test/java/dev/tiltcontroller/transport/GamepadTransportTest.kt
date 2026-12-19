package dev.tiltcontroller.transport

import dev.tiltcontroller.Control
import dev.tiltcontroller.ControllerState
import dev.tiltcontroller.GamepadInput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class GamepadTransportTest {
    private val loopback = InetAddress.getByName("127.0.0.1")

    @Test
    fun `UDP waits for a reply sends button transitions and disconnects neutral`() {
        DatagramSocket(0, loopback).use { server ->
            server.soTimeout = 2_000
            val statuses = LinkedBlockingQueue<LinkStatus>()
            val transport = GamepadTransport({ it() }, { statuses.offer(it) }, {})
            val datagram = DatagramPacket(ByteArray(32), 32)
            fun receive(): ByteArray {
                datagram.length = datagram.data.size
                server.receive(datagram)
                return datagram.data.copyOf(datagram.length)
            }
            fun nextState(predicate: (ByteArray) -> Boolean): ByteArray {
                val deadline = System.nanoTime() + 2_000_000_000
                while (System.nanoTime() < deadline) {
                    val packet = receive()
                    if (packet.size == 16 && packet[0] == 1.toByte() && predicate(packet)) return packet
                }
                error("Missing state packet")
            }
            try {
                transport.connect(PcEndpoint("127.0.0.1", server.localPort, wired = false))
                val reply = receive()
                assertEquals(2.toByte(), reply[0])
                assertEquals(10, reply.size)
                reply[0] = 3
                server.send(DatagramPacket(reply, reply.size, datagram.socketAddress))
                assertEquals(LinkStatus.OFFLINE, statuses.poll(2, TimeUnit.SECONDS))
                assertEquals(LinkStatus.CONNECTING, statuses.poll(2, TimeUnit.SECONDS))
                assertEquals(LinkStatus.CONNECTED, statuses.poll(2, TimeUnit.SECONDS))
                nextState { it[5] == 0.toByte() }
                val pressed = ControllerState().withInput(Control.A, GamepadInput(1f))
                transport.submit(pressed)
                transport.submit(ControllerState())
                nextState { it[5] == 0x10.toByte() }
                nextState { it[5] == 0.toByte() }
                transport.submit(pressed)
                nextState { it[5] == 0x10.toByte() }
                transport.stop()
                val neutral = nextState { it[5] == 0.toByte() }
                assertArrayEquals(ByteArray(12), neutral.copyOfRange(4, neutral.size))
            } finally {
                transport.close()
            }
        }
    }

    @Test
    fun `pairing sends a PIN once and stops on rejection`() {
        DatagramSocket(0, loopback).use { server ->
            server.soTimeout = 2000
            val statuses = LinkedBlockingQueue<LinkStatus>()
            val transport = GamepadTransport({ it() }, { statuses.offer(it) }, {})
            try {
                transport.connect(PcEndpoint("127.0.0.1", server.localPort, false, 123456))
                val frame = DatagramPacket(ByteArray(32), 32)
                server.receive(frame)
                assertEquals(14, frame.length)
                assertEquals(5.toByte(), frame.data[0])
                assertEquals(123456, ByteBuffer.wrap(frame.data).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(10))
                frame.data[0] = 6
                server.send(DatagramPacket(frame.data, 10, frame.socketAddress))
                assertEquals(LinkStatus.OFFLINE, statuses.poll(2, TimeUnit.SECONDS))
                assertEquals(LinkStatus.CONNECTING, statuses.poll(2, TimeUnit.SECONDS))
                assertEquals(LinkStatus.WRONG_PIN, statuses.poll(2, TimeUnit.SECONDS))
            } finally {
                transport.close()
            }
        }
    }

    @Test
    fun `wireless retries a busy transport handoff and then sends state`() {
        DatagramSocket(0, loopback).use { server ->
            server.soTimeout = 2000
            val statuses = LinkedBlockingQueue<LinkStatus>()
            val transport = GamepadTransport({ it() }, { statuses.offer(it) }, {})
            try {
                transport.connect(PcEndpoint("127.0.0.1", server.localPort, false, 123456))
                for (reply in listOf(8, 3)) {
                    val frame = DatagramPacket(ByteArray(32), 32)
                    server.receive(frame)
                    assertEquals(14, frame.length)
                    frame.data[0] = reply.toByte()
                    server.send(DatagramPacket(frame.data, 10, frame.socketAddress))
                }
                assertEquals(LinkStatus.OFFLINE, statuses.poll(2, TimeUnit.SECONDS))
                assertEquals(LinkStatus.CONNECTING, statuses.poll(2, TimeUnit.SECONDS))
                assertEquals(LinkStatus.CONNECTED, statuses.poll(2, TimeUnit.SECONDS))
                val state = DatagramPacket(ByteArray(32), 32)
                server.receive(state)
                assertEquals(16, state.length)
            } finally {
                transport.close()
            }
        }
    }

    @Test
    fun `USB reads a split frame and prefixes the outgoing state length`() {
        ServerSocket(0, 1, loopback).use { server ->
            openPacketLink(PcEndpoint("", server.localPort, wired = true)).use { link ->
                server.accept().use { peer ->
                    peer.soTimeout = 2_000
                    val reply = byteArrayOf(4, 1, -1, 50)
                    val outbound = peer.getOutputStream()
                    outbound.write(byteArrayOf(4, reply[0]))
                    val incoming = ByteBuffer.allocate(64)
                    assertEquals(0, link.receive(incoming))
                    outbound.write(reply, 1, reply.size - 1)
                    val end = System.nanoTime() + 2_000_000_000
                    var count = 0
                    while (count == 0 && System.nanoTime() < end) {
                        count = link.receive(incoming)
                        if (count == 0) Thread.sleep(1)
                    }
                    assertEquals(4, count)
                    assertArrayEquals(reply, incoming.array().copyOf(count))

                    val state = ByteArray(16).apply { this[0] = 1; this[1] = 1 }
                    link.send(ByteBuffer.wrap(state))
                    val stream = peer.getInputStream()
                    assertEquals(16, stream.read())
                    val received = ByteArray(16)
                    var offset = 0
                    while (offset < received.size) {
                        val read = stream.read(received, offset, received.size - offset)
                        assertTrue(read > 0)
                        offset += read
                    }
                    assertArrayEquals(state, received)
                }
            }
        }
    }
}
