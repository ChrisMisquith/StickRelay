use std::net::{SocketAddr, UdpSocket};
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread;
use std::time::{Duration, Instant};
use std::{fmt, io};

use crate::protocol::{ControllerState, Packet, Rumble, encode_pong, is_newer_sequence};

const WATCHDOG_TIMEOUT: Duration = Duration::from_millis(200);
const IDLE_POLL: Duration = Duration::from_millis(1);
const REPORT_RETRY: Duration = Duration::from_millis(5);
const RUMBLE_REFRESH: Duration = Duration::from_millis(300);
const STATUS_PERIOD: Duration = Duration::from_secs(1);

pub trait Gamepad {
    /// A false result means the target is temporarily unable to accept a report.
    fn update(&mut self, state: ControllerState) -> io::Result<bool>;
    fn poll_rumble(&mut self) -> io::Result<Option<Rumble>>;
}

pub struct ReceiverStatus {
    pub peer: Option<SocketAddr>,
    pub hz: f64,
    pub stale_drops: u64,
    pub watchdog: &'static str,
    pub rumble: Rumble,
}

impl fmt::Display for ReceiverStatus {
    fn fmt(&self, out: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(out, "client ")?;
        if let Some(peer) = self.peer {
            write!(out, "{peer}")?;
        } else {
            write!(out, "-")?;
        }
        write!(
            out,
            " | rx {:5.1} Hz | stale drops {} | watchdog {} | rumble {}/{}",
            self.hz,
            self.stale_drops,
            self.watchdog,
            self.rumble.large_motor,
            self.rumble.small_motor,
        )
    }
}

#[derive(Default)]
struct Session {
    last_sender: Option<(SocketAddr, u16)>,
    last_state_at: Option<Instant>,
    stale_drops: u64,
}

impl Session {
    fn accept(&mut self, peer: SocketAddr, seq: u16, now: Instant) -> bool {
        if let Some((last_peer, last_seq)) = self.last_sender {
            if peer != last_peer && self.last_state_at.is_some() {
                return false;
            }
            if peer == last_peer && !is_newer_sequence(seq, last_seq) {
                self.stale_drops += 1;
                return false;
            }
        }
        self.last_sender = Some((peer, seq));
        self.last_state_at = Some(now);
        true
    }

    fn expire(&mut self, now: Instant) -> bool {
        if self
            .last_state_at
            .is_some_and(|last| now.duration_since(last) >= WATCHDOG_TIMEOUT)
        {
            self.last_state_at = None;
            return true;
        }
        false
    }

    fn peer(&self) -> Option<SocketAddr> {
        self.last_sender.map(|(peer, _)| peer)
    }

    fn watchdog(&self) -> &'static str {
        if self.last_state_at.is_some() {
            "armed"
        } else if self.last_sender.is_some() {
            "neutral"
        } else {
            "waiting"
        }
    }
}

pub fn run(
    socket: &UdpSocket,
    gamepad: &mut impl Gamepad,
    stop: &AtomicBool,
    pin: Option<u32>,
    mut on_status: impl FnMut(ReceiverStatus),
) -> io::Result<()> {
    socket.set_nonblocking(true)?;
    let mut pairing = pin.map(crate::pairing::Pairing::new);
    let mut buffer = [0; 512];
    let mut session = Session::default();
    let mut rumble = Rumble::default();
    let mut rumble_at = Instant::now();
    let mut pending = None;
    let mut accepted = 0u64;
    let mut status_at = Instant::now();

    while !stop.load(Ordering::Relaxed) {
        let now = Instant::now();
        if session.expire(now) {
            let neutral = ControllerState::default();
            pending = if gamepad.update(neutral)? {
                None
            } else {
                Some((neutral, now + REPORT_RETRY))
            };
        }

        let datagram = receive(socket, &mut buffer)?;
        if let Some((len, peer)) = datagram {
            let bytes = &buffer[..len];
            if len == 10 && bytes[..2] == [7, 1] {
                buffer[0] = 3;
                let _ = socket.send_to(&buffer[..10], peer);
            } else if let Some(gate) = pairing.as_mut()
                && len == 14
                && bytes[..2] == [5, 1]
            {
                let busy = session.last_state_at.is_some() && session.peer() != Some(peer);
                if let Some(reply) = gate.request(peer, bytes, now, busy) {
                    let _ = socket.send_to(&reply, peer);
                }
            } else if pairing.as_ref().is_none_or(|p| p.allows(peer, now)) {
                match Packet::decode(bytes) {
                    Some(Packet::State(state)) if session.accept(peer, state.seq, now) => {
                        accepted += 1;
                        pending = if gamepad.update(state)? {
                            None
                        } else {
                            Some((state, now + REPORT_RETRY))
                        };
                    }
                    Some(Packet::Ping(timestamp)) => {
                        if let Some(gate) = pairing.as_mut() {
                            gate.refresh(peer, now);
                        }
                        let _ = socket.send_to(&encode_pong(timestamp), peer);
                    }
                    _ => {}
                }
            }
        }
        if let Some((state, retry_at)) = pending
            && now >= retry_at
        {
            pending = if gamepad.update(state)? {
                None
            } else {
                Some((state, now + REPORT_RETRY))
            };
        }

        for _ in 0..4 {
            let Some(event) = gamepad.poll_rumble()? else {
                break;
            };
            rumble = event;
            if let Some(peer) = session.peer().filter(|_| session.last_state_at.is_some()) {
                let _ = socket.send_to(&event.encode(), peer);
                rumble_at = now;
            }
        }
        if now.duration_since(rumble_at) >= RUMBLE_REFRESH
            && let Some(peer) = session.peer().filter(|_| session.last_state_at.is_some())
        {
            // Repeating the current value recovers a missed start or stop datagram.
            let _ = socket.send_to(&rumble.encode(), peer);
            rumble_at = now;
        }

        let elapsed = now.duration_since(status_at);
        if elapsed >= STATUS_PERIOD {
            on_status(ReceiverStatus {
                peer: session.peer(),
                hz: accepted as f64 / elapsed.as_secs_f64(),
                stale_drops: session.stale_drops,
                watchdog: session.watchdog(),
                rumble,
            });
            status_at = now;
            accepted = 0;
        }
        if datagram.is_none() {
            thread::sleep(IDLE_POLL);
        }
    }
    Ok(())
}

fn receive(socket: &UdpSocket, buffer: &mut [u8]) -> io::Result<Option<(usize, SocketAddr)>> {
    match socket.recv_from(buffer) {
        Ok(datagram) => Ok(Some(datagram)),
        Err(error)
            if matches!(
                error.kind(),
                io::ErrorKind::WouldBlock
                    | io::ErrorKind::Interrupted
                    | io::ErrorKind::ConnectionReset
                    | io::ErrorKind::ConnectionRefused
            ) || error.raw_os_error() == Some(10040) =>
        {
            // Windows reports WSAEMSGSIZE for a UDP datagram larger than the buffer.
            Ok(None)
        }
        Err(error) => Err(error),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::protocol::{encode_ping, encode_pong};
    use std::sync::mpsc;

    #[test]
    fn watchdog_trips_at_200_ms_and_keeps_rejecting_old_packets() {
        let mut session = Session::default();
        let peer = "127.0.0.1:5556".parse().unwrap();
        let other = "127.0.0.1:5557".parse().unwrap();
        let start = Instant::now();
        assert!(session.accept(peer, u16::MAX, start));
        assert!(session.accept(peer, 0, start));
        let before = start + Duration::from_millis(199);
        assert!(!session.accept(peer, u16::MAX, before));
        assert!(!session.accept(other, 1, before));
        assert_eq!(session.stale_drops, 1);
        assert!(!session.expire(before));
        let deadline = start + WATCHDOG_TIMEOUT;
        assert!(session.expire(deadline));
        assert!(!session.expire(deadline));
        assert!(!session.accept(peer, 0, deadline));
        assert!(session.accept(peer, 1, deadline));
        let deadline = deadline + WATCHDOG_TIMEOUT;
        assert!(session.expire(deadline));
        assert!(session.accept(other, u16::MAX, deadline));
        assert_eq!(session.peer(), Some(other));
    }

    #[test]
    fn valid_updates_extend_the_deadline() {
        let mut session = Session::default();
        let peer = "127.0.0.1:5556".parse().unwrap();
        let start = Instant::now();
        assert!(session.accept(peer, 20, start));
        let next = start + Duration::from_millis(100);
        assert!(session.accept(peer, 21, next));
        assert!(!session.expire(start + WATCHDOG_TIMEOUT));
        assert!(session.expire(next + WATCHDOG_TIMEOUT));
    }

    #[test]
    fn loopback_handles_input_pong_rumble_and_failsafe() {
        struct TestPad {
            reports: mpsc::Sender<ControllerState>,
            notification: Option<Rumble>,
            retry_neutral: bool,
        }

        impl Gamepad for TestPad {
            fn update(&mut self, state: ControllerState) -> io::Result<bool> {
                if state == ControllerState::default() && std::mem::take(&mut self.retry_neutral) {
                    return Ok(false);
                }
                self.reports.send(state).unwrap();
                if state.buttons != 0 {
                    self.notification = Some(Rumble {
                        large_motor: 70,
                        small_motor: 120,
                    });
                }
                Ok(true)
            }

            fn poll_rumble(&mut self) -> io::Result<Option<Rumble>> {
                Ok(self.notification.take())
            }
        }

        let server = UdpSocket::bind("127.0.0.1:0").unwrap();
        let client = UdpSocket::bind("127.0.0.1:0").unwrap();
        client.connect(server.local_addr().unwrap()).unwrap();
        let limit = Duration::from_secs(3);
        client.set_read_timeout(Some(limit)).unwrap();
        let (send, reports) = mpsc::channel();
        let stop = AtomicBool::new(false);
        thread::scope(|scope| {
            // Stop the loop even if a test assertion panics.
            struct StopOnDrop<'a>(&'a AtomicBool);
            impl Drop for StopOnDrop<'_> {
                fn drop(&mut self) {
                    self.0.store(true, Ordering::Relaxed);
                }
            }
            let worker = scope.spawn(|| {
                run(
                    &server,
                    &mut TestPad {
                        reports: send,
                        notification: None,
                        retry_neutral: true,
                    },
                    &stop,
                    None,
                    |_| {},
                )
            });
            let finish = StopOnDrop(&stop);
            let state = ControllerState {
                seq: 1,
                buttons: 0x1000,
                lx: -16384,
                rt: 170,
                ..ControllerState::default()
            };
            client.send(&state.encode()).unwrap();
            assert_eq!(reports.recv_timeout(limit).unwrap(), state);
            let mut packet = [0; 32];
            let read = client.recv(&mut packet).unwrap();
            assert_eq!(&packet[..read], &[4, 1, 70, 120]);
            // Continue pinging after input stops. Pings and duplicate reports do not reset it.
            let timestamp = u64::MAX;
            client.send(&state.encode()).unwrap();
            client.send(&encode_ping(timestamp)).unwrap();
            let read = client.recv(&mut packet).unwrap();
            assert_eq!(&packet[..read], &encode_pong(timestamp));
            assert_eq!(
                reports.recv_timeout(limit).unwrap(),
                ControllerState::default()
            );
            drop(finish);
            worker.join().unwrap().unwrap();
        });
    }
}
