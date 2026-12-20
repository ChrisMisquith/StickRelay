package dev.tiltcontroller.transport

import com.southernstorm.noise.protocol.HandshakeState
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SecureLinkTest {
    private class Receiver : PacketLink {
        private val state = HandshakeState("Noise_XX_25519_ChaChaPoly_SHA256", HandshakeState.RESPONDER)
        private val reply = ByteArray(97)
        var receivedIdentity = false

        init {
            state.localKeyPair.generateKeyPair()
            state.start()
        }

        override fun send(packet: ByteBuffer) {
            when (packet.get(0).toInt()) {
                11 -> {
                    state.readMessage(packet.array(), 1, 32, ByteArray(0), 0)
                    reply[0] = 12
                    state.writeMessage(reply, 1, ByteArray(0), 0, 0)
                }
                13 -> {
                    state.readMessage(packet.array(), 1, 65, ByteArray(1), 0)
                    receivedIdentity = true
                }
                else -> error("Unexpected plaintext or state")
            }
        }

        var incoming = reply
        override fun receive(packet: ByteBuffer): Int {
            packet.put(incoming)
            return incoming.size
        }

        fun response(data: ByteArray): ByteArray {
            val encrypted = ByteBuffer.allocate(25 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            encrypted.put(14).putLong(1)
            val sender = state.split().sender
            sender.setNonce(1)
            sender.encryptWithAd(null, data, 0, encrypted.array(), 9, data.size)
            return encrypted.array()
        }

        override fun close() = state.destroy()
    }

    @Test fun changedPcKeyStopsBeforeSendingControllerIdentity() {
        val saved = Receiver().use { pc -> negotiate(pc, null) { true }.use { it.identity } }
        Receiver().use { other ->
            assertThrows(IOException::class.java) { negotiate(other, saved) { true } }
            assertFalse(other.receivedIdentity)
        }
    }

    @Test fun authenticatedRepliesRejectEditsAndDuplicates() {
        Receiver().use { pc ->
            negotiate(pc, null) { true }.use { link ->
                val packet = ByteBuffer.allocate(64)
                val frame = pc.response(byteArrayOf(4, 1, 12, 35))
                pc.incoming = frame.copyOf().also { it[10] = (it[10].toInt() xor 1).toByte() }
                assertEquals(0, link.receive(packet))
                pc.incoming = frame
                assertEquals(4, link.receive(packet))
                assertEquals(0, link.receive(packet))
            }
        }
    }

    @Test fun busyAndRevokedAreDistinct() {
        for ((code, status) in listOf(3 to LinkStatus.BUSY, 4 to LinkStatus.REVOKED)) {
            Receiver().use { pc ->
                negotiate(pc, null) { true }.use { link ->
                    pc.incoming = pc.response(byteArrayOf(code.toByte()))
                    val error = assertThrows(PairingFailure::class.java) { link.receive(ByteBuffer.allocate(64)) }
                    assertEquals(status, error.status)
                }
            }
        }
    }
}
