package dev.tiltcontroller.transport

import dev.tiltcontroller.ControllerState
import dev.tiltcontroller.protocol.GamepadWire
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.locks.LockSupport

internal enum class LinkStatus(val label: String) {
    OFFLINE("PC"),
    CONNECTING("Connecting…"),
    CONNECTED("PC ready"),
    WAITING("PC offline"),
    FAILED("PC offline"),
    VERIFY("Compare codes"),
    REVOKED("Pair again"),
    BUSY("PC busy"),
}

internal class GamepadTransport(
    private val dispatch: (() -> Unit) -> Unit,
    private val onStatus: (LinkStatus) -> Unit,
    private val onRumble: (Int) -> Unit,
    private val trust: ControllerTrust? = null,
    private val onCode: (String?) -> Unit = {},
    private val onTrusted: (PcEndpoint) -> Unit = {},
) {
    private class Session(val endpoint: PcEndpoint) {
        @Volatile var confirmed: String? = null
        @Volatile var stopped = false
        @Volatile var connected = false
        @Volatile var thread: Thread? = null
        val edges = ArrayBlockingQueue<ControllerState>(32)
    }

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "controller-link") }
    @Volatile private var active: Session? = null
    @Volatile private var latest = ControllerState()
    private var lastDiscreteInputs = 0

    // Called from Android's main thread. The sender never reads Compose state directly.
    fun submit(state: ControllerState) {
        val session = active
        val discreteInputs = GamepadWire.discreteInputs(state)
        latest = state
        if (session?.connected == true && discreteInputs != lastDiscreteInputs) {
            if (!session.edges.offer(state)) {
                session.edges.poll()
                session.edges.offer(state)
            }
            LockSupport.unpark(session.thread)
        }
        lastDiscreteInputs = discreteInputs
    }

    fun connect(endpoint: PcEndpoint) {
        // Only the JVM loopback test harness can omit a credential store.
        require(trust != null || endpoint.socketAddress().address.isLoopbackAddress)
        stop()
        val session = Session(endpoint)
        active = session
        onStatus(LinkStatus.CONNECTING)
        worker.execute { run(session) }
    }

    fun confirm(code: String) { active?.confirmed = code }

    fun stop() {
        onCode(null)
        val session = active
        active = null
        if (session != null) {
            session.stopped = true
            LockSupport.unpark(session.thread)
        }
        onRumble(0)
        onStatus(LinkStatus.OFFLINE)
    }

    fun close() {
        stop()
        worker.shutdown()
    }

    private fun run(session: Session) {
        if (session.stopped) return
        session.thread = Thread.currentThread()
        try {
            var endpoint = session.endpoint
            var failures = 0
            while (!session.stopped) {
                try {
                    streamConnection(session, endpoint)
                    break
                } catch (error: IOException) {
                    session.connected = false
                    session.edges.clear()
                    val status = (error as? PairingFailure)?.status ?: LinkStatus.WAITING
                    report(session) { onCode(null); onRumble(0); onStatus(status) }
                    if (session.stopped || status == LinkStatus.REVOKED || status == LinkStatus.FAILED) break
                    // A changed DHCP address is only a hint. Authentication still requires the saved PC key.
                    if (!endpoint.wired && trust?.id != null && ++failures % 2 == 0) {
                        val found = runCatching { discoverPcs(endpoint.port) }.getOrDefault(emptyList())
                        if (found.isNotEmpty()) endpoint = endpoint.copy(address = found[(failures / 2 - 1) % found.size])
                    }
                    LockSupport.parkNanos(1_000_000_000L)
                }
            }
        } catch (_: java.security.GeneralSecurityException) {
            report(session) { onStatus(LinkStatus.FAILED) }
        } catch (_: SecurityException) {
            report(session) { onStatus(LinkStatus.FAILED) }
        } finally {
            session.connected = false
            session.thread = null
        }
    }

    private fun streamConnection(session: Session, endpoint: PcEndpoint) {
        openPacketLink(endpoint).use { link ->
            // USB uses the local bridge. Only loopback tests can omit the trust store.
            if (endpoint.wired || trust == null) return stream(session, link)

            val identity = try {
                trust.load()
            } catch (_: IOException) {
                throw PairingFailure(LinkStatus.FAILED)
            }
            val needsConfirmation = identity == null
            negotiate(link, identity) { !session.stopped }.use { secure ->
                if (needsConfirmation) {
                    report(session) {
                        onCode(secure.code)
                        onStatus(LinkStatus.VERIFY)
                    }
                }
                stream(session, secure, endpoint, needsConfirmation)
            }
        }
    }

    private fun stream(
        session: Session,
        link: PacketLink,
        endpoint: PcEndpoint = session.endpoint,
        needsConfirmation: Boolean = false,
    ) {
        val statePacket = ByteBuffer.allocate(GamepadWire.STATE_SIZE)
        val pingPacket = ByteBuffer.allocate(GamepadWire.TIMESTAMP_SIZE)
        val incoming = ByteBuffer.allocate(512)
        val neutral = ControllerState()
        var sequence = 0
        var nextState = 0L
        var nextPing = 0L
        var sentPing = 0uL
        var lastPong = System.nanoTime()
        var lastRumble = lastPong
        var rumble = 0
        var streaming = false

        fun sendState(value: ControllerState) {
            statePacket.clear()
            GamepadWire.writeState(value, sequence++, statePacket.array())
            link.send(statePacket)
            streaming = true
        }

        try {
            while (!session.stopped) {
                val now = System.nanoTime()
                if (nextPing == 0L || now - nextPing >= 0) {
                    sentPing = (now / 1_000).toULong()
                    pingPacket.clear()
                    GamepadWire.writePing(sentPing, pingPacket.array())
                    link.send(pingPacket)
                    nextPing = now + PING_INTERVAL
                }
                for (index in 0 until 8) {
                    incoming.clear()
                    val length = link.receive(incoming)
                    if (length == 0) break
                    if (length == SecureLink.WAITING_FOR_PC) {
                        lastPong = now
                        continue
                    }
                    val bytes = incoming.array()
                    if (GamepadWire.isPong(bytes, length, sentPing)) {
                        lastPong = now
                        if (session.connected) continue
                        if (link is SecureLink) {
                            if (needsConfirmation) {
                                if (session.confirmed != link.code || session.stopped) continue
                                trust?.save(link.identity, link.id)
                            }
                            report(session) { onCode(null); onTrusted(endpoint) }
                        }
                        nextState = now
                        session.connected = true
                        report(session) { onStatus(LinkStatus.CONNECTED) }
                    } else if (session.connected) {
                        val motors = GamepadWire.readRumble(bytes, length) ?: continue
                        lastRumble = now
                        val strength = maxOf(motors.largeMotor, motors.smallMotor)
                        if (rumble != strength) {
                            rumble = strength
                            report(session) { onRumble(strength) }
                        }
                    }
                }
                if (now - lastPong >= REPLY_TIMEOUT) throw IOException("Receiver timed out")
                if (rumble > 0 && now - lastRumble >= RUMBLE_TIMEOUT) {
                    rumble = 0
                    report(session) { onRumble(0) }
                }
                if (session.connected) {
                    for (index in 0 until 8) {
                        val edge = session.edges.poll() ?: break
                        sendState(edge)
                    }
                    if (now - nextState >= 0) {
                        sendState(latest)
                        nextState += STATE_INTERVAL
                        if (now - nextState >= 0) nextState = now + STATE_INTERVAL
                    }
                }
                // Wake early for button transitions. All socket I/O runs on this worker.
                val delay = if (session.connected) (nextState - System.nanoTime()).coerceIn(1, 1_000_000) else 1_000_000
                LockSupport.parkNanos(delay)
            }
        } finally {
            if (streaming) runCatching { sendState(neutral) }
        }
    }

    private fun report(session: Session, callback: () -> Unit) {
        dispatch { if (active === session && !session.stopped) callback() }
    }
}

private const val STATE_INTERVAL = 5_000_000L
private const val PING_INTERVAL = 250_000_000L
private const val REPLY_TIMEOUT = 1_500_000_000L
private const val RUMBLE_TIMEOUT = 1_000_000_000L
