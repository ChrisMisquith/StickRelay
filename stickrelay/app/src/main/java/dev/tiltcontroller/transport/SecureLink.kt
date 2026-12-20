package dev.tiltcontroller.transport

import com.southernstorm.noise.protocol.CipherStatePair
import com.southernstorm.noise.protocol.HandshakeState
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.util.concurrent.locks.LockSupport
import javax.crypto.BadPaddingException

internal class PairingFailure(val status: LinkStatus) : IOException()

private fun ByteArray.shortId() = take(6).joinToString("") { "%02X".format(it) }

// XX authenticates both static keys. Verify the handshake hash on both displays once.
// On reconnect, check the PC key before sending the device identity.
internal fun negotiate(
    link: PacketLink,
    identity: Identity?,
    running: () -> Boolean,
): SecureLink {
    val handshake = HandshakeState("Noise_XX_25519_ChaChaPoly_SHA256", HandshakeState.INITIATOR)
    try {
        val local = handshake.localKeyPair
        if (identity == null) local.generateKeyPair() else local.setPrivateKey(identity.secret, 0)
        handshake.start()
        val frame = ByteBuffer.allocate(512)
        fun send(type: Byte, payload: ByteArray) {
            frame.clear()
            frame.put(type)
            val n = handshake.writeMessage(frame.array(), 1, payload, 0, payload.size)
            frame.position(0).limit(1 + n)
            link.send(frame)
        }
        send(11, byteArrayOf())
        val deadline = System.nanoTime() + 1_200_000_000L
        while (running() && System.nanoTime() < deadline) {
            frame.clear()
            if (link.receive(frame) != 97 || frame.get(0).toInt() != 12) {
                LockSupport.parkNanos(5_000_000)
                continue
            }
            handshake.readMessage(frame.array(), 1, 96, ByteArray(32), 0)
            val pc = ByteArray(32).also { handshake.remotePublicKey.getPublicKey(it, 0) }
            if (identity != null && !identity.pc.contentEquals(pc)) throw IOException("Different PC")
            val secret = ByteArray(32).also { local.getPrivateKey(it, 0) }
            val id = ByteArray(32).also { local.getPublicKey(it, 0) }.shortId()
            send(13, byteArrayOf(if (identity == null) 1 else 0))
            val code = handshake.handshakeHash.shortId()
            return SecureLink(link, handshake.split(), Identity(secret, pc), id, code)
        }
        throw IOException("Handshake timeout")
    } catch (e: GeneralSecurityException) {
        throw IOException("Handshake failed", e)
    } finally {
        handshake.destroy()
    }
}

internal class SecureLink(
    private val link: PacketLink,
    private val keys: CipherStatePair,
    val identity: Identity,
    val id: String,
    val code: String,
) : PacketLink {
    private val frame = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN)
    private var sent = 0L
    private var received = 0L

    override fun send(packet: ByteBuffer) {
        frame.clear()
        frame.put(14).putLong(++sent)
        keys.sender.setNonce(sent)
        val n = keys.sender.encryptWithAd(null, packet.array(), packet.position(), frame.array(), 9, packet.remaining())
        frame.position(0).limit(n + 9)
        link.send(frame)
    }

    override fun receive(packet: ByteBuffer): Int {
        frame.clear()
        val size = link.receive(frame)
        if (size !in 26..41 || frame.get(0).toInt() != 14) return 0
        val counter = frame.getLong(1)
        if (counter <= received) return 0
        keys.receiver.setNonce(counter)
        val n = try {
            keys.receiver.decryptWithAd(null, frame.array(), 9, packet.array(), 0, size - 9)
        } catch (_: BadPaddingException) {
            return 0
        }
        received = counter
        if (n == 1) {
            when (packet.get(0).toInt()) {
                2 -> return WAITING_FOR_PC
                3 -> throw PairingFailure(LinkStatus.BUSY)
                4 -> throw PairingFailure(LinkStatus.REVOKED)
            }
        }
        return n
    }

    override fun close() = keys.destroy()

    companion object { const val WAITING_FOR_PC = -1 }
}
