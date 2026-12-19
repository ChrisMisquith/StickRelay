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
    WRONG_PIN("Check PIN"),
    BUSY("PC busy"),
}

internal class GamepadTransport(
    private val dispatch: (() -> Unit) -> Unit,
    private val onStatus: (LinkStatus) -> Unit,
    private val onRumble: (Int) -> Unit,
) {
    private class Session(val endpoint: PcEndpoint) {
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
        stop()
        val session = Session(endpoint)
        active = session
        onStatus(LinkStatus.CONNECTING)
        worker.execute { run(session) }
    }

    fun stop() {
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
            while (!session.stopped) {
                try {
                    openPacketLink(session.endpoint).use { stream(session, it) }
                    break
                } catch (error: IOException) {
                    if (!session.endpoint.wired) throw error
                    session.connected = false
                    session.edges.clear()
                    report(session) {
                        onRumble(0)
                        onStatus(LinkStatus.WAITING)
                    }
                    // The desktop may still be waiting for USB authorization or a cable.
                    LockSupport.parkNanos(1_000_000_000L)
                }
            }
        } catch (_: IOException) {
            report(session) {
                onRumble(0)
                onStatus(LinkStatus.FAILED)
            }
        } catch (_: SecurityException) {
            report(session) { onStatus(LinkStatus.FAILED) }
        } finally {
            session.connected = false
            session.thread = null
        }
    }

    private fun stream(session: Session, link: PacketLink) {
        val statePacket = ByteBuffer.allocate(GamepadWire.STATE_SIZE)
        val pingPacket = ByteBuffer.allocate(GamepadWire.TIMESTAMP_SIZE)
        val pin = session.endpoint.pin.takeUnless { session.endpoint.wired }
        val pairPacket = ByteBuffer.allocate(GamepadWire.PAIR_SIZE)
        val incoming = ByteBuffer.allocate(512)
        val neutral = ControllerState()
        var sequence = 0
        var nextState = 0L
        var nextPing = 0L
        val openedAt = System.nanoTime()
        var sentPing = 0uL
        var lastPong = openedAt
        var lastRumble = openedAt
        var rumble = 0
        var streaming = false
        var status = LinkStatus.CONNECTING

        fun sendState(value: ControllerState) {
            statePacket.clear()
            GamepadWire.writeState(value, sequence++, statePacket.array())
            link.send(statePacket)
            streaming = true
        }

        fun showStatus(next: LinkStatus) {
            if (status == next) return
            status = next
            report(session) { onStatus(next) }
        }

        try {
            while (!session.stopped) {
                val now = System.nanoTime()
                if (nextPing == 0L || now - nextPing >= 0) {
                    sentPing = (now / 1_000).toULong()
                    if (!session.connected && pin != null) {
                        pairPacket.clear()
                        GamepadWire.writePairing(sentPing, pin, pairPacket.array())
                        link.send(pairPacket)
                    } else {
                        pingPacket.clear()
                        GamepadWire.writePing(sentPing, pingPacket.array())
                        link.send(pingPacket)
                    }
                    nextPing = now + PING_INTERVAL
                }
                for (index in 0 until 8) {
                    incoming.clear()
                    val length = link.receive(incoming)
                    if (length == 0) break
                    val bytes = incoming.array()
                    when (val reply = GamepadWire.reply(bytes, length, sentPing)) {
                        GamepadWire.Reply.ACCEPTED -> {
                            lastPong = now
                            if (!session.connected) {
                                nextState = now
                                session.connected = true
                                showStatus(LinkStatus.CONNECTED)
                            }
                        }
                        GamepadWire.Reply.WRONG_PIN, GamepadWire.Reply.BUSY -> {
                            if (session.connected || pin == null) continue
                            // A transport switch needs time for the previous sender's watchdog.
                            if (reply == GamepadWire.Reply.BUSY && now - openedAt < HANDOFF_GRACE) continue
                            showStatus(if (reply == GamepadWire.Reply.BUSY) LinkStatus.BUSY else LinkStatus.WRONG_PIN)
                            return
                        }
                        null -> {
                            if (!session.connected) continue
                            val motors = GamepadWire.readRumble(bytes, length) ?: continue
                            lastRumble = now
                            val strength = maxOf(motors.largeMotor, motors.smallMotor)
                            if (rumble != strength) {
                                rumble = strength
                                report(session) { onRumble(strength) }
                            }
                        }
                    }
                }
                if (session.connected && now - lastPong >= REPLY_TIMEOUT) {
                    session.connected = false
                    session.edges.clear()
                    rumble = 0
                    report(session) { onRumble(0) }
                    showStatus(LinkStatus.WAITING)
                } else if (status == LinkStatus.CONNECTING && now - openedAt >= REPLY_TIMEOUT) {
                    showStatus(LinkStatus.WAITING)
                }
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

private const val HANDOFF_GRACE = 750_000_000L
private const val STATE_INTERVAL = 5_000_000L
private const val PING_INTERVAL = 250_000_000L
private const val REPLY_TIMEOUT = 1_500_000_000L
private const val RUMBLE_TIMEOUT = 1_000_000_000L
