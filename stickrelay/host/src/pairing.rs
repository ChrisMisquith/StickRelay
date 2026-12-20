use crate::protocol::Packet;
use crate::trust::{Key, Trust};
use snow::{Builder, HandshakeState, StatelessTransportState};
use std::{
    io,
    net::{SocketAddr, UdpSocket},
    sync::mpsc::Receiver,
    time::{Duration, Instant},
};

// UDP frames: 11/12/13 = Noise XX messages, 14 = counter (LE u64) + authenticated payload.
// A fresh handshake creates independent directional keys for every connection.
pub(crate) fn builder() -> Builder<'static> {
    Builder::new("Noise_XX_25519_ChaChaPoly_SHA256".parse().unwrap())
}

struct Hello {
    peer: SocketAddr,
    state: HandshakeState,
    expires: Instant,
}

struct Link {
    peer: SocketAddr,
    key: Key,
    crypto: StatelessTransportState,
    sent: u64,
    received: u64,
    expires: Instant,
    code: String,
}

impl Link {
    fn send(&mut self, socket: &UdpSocket, data: &[u8]) {
        let mut frame = [0; 64];
        frame[0] = 14;
        self.sent += 1;
        frame[1..9].copy_from_slice(&self.sent.to_le_bytes());
        if let Ok(n) = self.crypto.write_message(self.sent, data, &mut frame[9..]) {
            let _ = socket.send_to(&frame[..9 + n], self.peer);
        }
    }

    fn open(&mut self, frame: &[u8]) -> Option<Packet> {
        if !(25..=41).contains(&frame.len()) {
            return None;
        }
        let counter = u64::from_le_bytes(frame[1..9].try_into().ok()?);
        if counter <= self.received {
            return None;
        }
        let mut data = [0; 32];
        let n = self
            .crypto
            .read_message(counter, &frame[9..], &mut data)
            .ok()?;
        self.received = counter;
        Packet::decode(&data[..n])
    }
}

pub struct Pairing {
    trust: Trust,
    commands: Receiver<String>,
    hello: Option<Hello>,
    link: Option<Link>,
    next_hello: Instant,
}

fn fingerprint(bytes: &[u8]) -> String {
    bytes[..6].iter().map(|b| format!("{b:02X}")).collect()
}

impl Pairing {
    pub fn new(commands: Receiver<String>) -> io::Result<Self> {
        let this = Self {
            trust: Trust::load()?,
            commands,
            hello: None,
            link: None,
            next_hello: Instant::now(),
        };
        this.notify();
        Ok(this)
    }

    fn notify(&self) {
        let code = self.link.as_ref().map_or("", |l| l.code.as_str());
        let ids: Vec<_> = self
            .trust
            .controllers
            .iter()
            .map(|key| fingerprint(key))
            .collect();
        use std::io::Write;
        let _ = writeln!(io::stdout().lock(), "TRUST\t{code}\t{}", ids.join(","));
    }

    pub(crate) fn tick(&mut self, now: Instant) -> io::Result<()> {
        if self.link.as_ref().is_some_and(|l| now >= l.expires) {
            self.link = None;
            self.notify();
        }
        while let Ok(command) = self.commands.try_recv() {
            if let Some(code) = command.strip_prefix("DENY ")
                && !code.is_empty()
                && self.link.as_ref().is_some_and(|l| l.code == code)
            {
                self.link = None;
            } else if let Some(code) = command.strip_prefix("ALLOW ")
                && let Some(link) = &mut self.link
                && !code.is_empty()
                && code == link.code
                && self.trust.controllers.len() < 16
            {
                self.trust.controllers.push(link.key);
                self.trust.save()?;
                link.code.clear();
                link.expires = now + Duration::from_secs(5);
            } else if let Some(id) = command.strip_prefix("FORGET ") {
                self.trust.controllers.retain(|key| fingerprint(key) != id);
                self.trust.save()?;
                if self
                    .link
                    .as_ref()
                    .is_some_and(|link| fingerprint(&link.key) == id)
                {
                    self.link = None;
                }
            }
            self.notify();
        }
        Ok(())
    }

    fn handshake(
        &mut self,
        socket: &UdpSocket,
        peer: SocketAddr,
        frame: &[u8],
        now: Instant,
        busy: bool,
    ) -> Option<()> {
        if frame.len() == 33 && frame[0] == 11 && now >= self.next_hello {
            self.next_hello = now + Duration::from_millis(150);
            let mut state = builder()
                .local_private_key(&self.trust.secret)
                .ok()?
                .build_responder()
                .ok()?;
            state.read_message(&frame[1..], &mut []).ok()?;
            let mut reply = [0; 97];
            reply[0] = 12;
            state.write_message(&[], &mut reply[1..]).ok()?;
            self.hello = Some(Hello {
                peer,
                state,
                expires: now + Duration::from_secs(3),
            });
            socket.send_to(&reply, peer).ok()?;
        } else if frame.len() == 66 && frame[0] == 13 {
            let hello = self.hello.as_mut()?;
            if hello.peer != peer || now >= hello.expires {
                return None;
            }
            let mut hello = self.hello.take()?;
            let mut request = [0];
            hello.state.read_message(&frame[1..], &mut request).ok()?;
            let key: Key = hello.state.get_remote_static()?.try_into().ok()?;
            let trusted = self.trust.controllers.contains(&key);
            let code = if trusted {
                String::new()
            } else {
                fingerprint(hello.state.get_handshake_hash())
            };
            let mut link = Link {
                peer,
                key,
                code,
                crypto: hello.state.into_stateless_transport_mode().ok()?,
                sent: 0,
                received: 0,
                expires: now + Duration::from_secs(if trusted { 4 } else { 60 }),
            };
            if busy {
                link.send(socket, &[3]);
            } else if !trusted && (request[0] != 1 || self.trust.controllers.len() >= 16) {
                link.send(socket, &[4]);
            } else {
                self.link = Some(link);
                self.notify();
            }
        }
        Some(())
    }

    pub(crate) fn receive(
        &mut self,
        socket: &UdpSocket,
        peer: SocketAddr,
        frame: &[u8],
        now: Instant,
        busy: bool,
    ) -> Option<Packet> {
        if frame.first() != Some(&14) {
            self.handshake(socket, peer, frame, now, busy);
            return None;
        }
        let link = self.link.as_mut().filter(|l| l.peer == peer)?;
        let packet = link.open(frame)?;
        if !link.code.is_empty() || busy {
            if matches!(packet, Packet::Ping(_)) {
                link.send(socket, &[if busy { 3 } else { 2 }]);
            }
            return None;
        }
        link.expires = now + Duration::from_secs(4);
        Some(packet)
    }
}

pub(crate) fn send(
    pairing: &mut Option<Pairing>,
    socket: &UdpSocket,
    peer: SocketAddr,
    data: &[u8],
) {
    if let Some(gate) = pairing
        && !peer.ip().is_loopback()
    {
        if let Some(link) = &mut gate.link
            && link.peer == peer
            && link.code.is_empty()
        {
            link.send(socket, data);
        }
    } else {
        let _ = socket.send_to(data, peer);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::protocol::encode_ping;

    fn connect(
        gate: &mut Pairing,
        secret: &[u8],
        now: Instant,
        new: bool,
    ) -> StatelessTransportState {
        let server = UdpSocket::bind("127.0.0.1:0").unwrap();
        let client = UdpSocket::bind("127.0.0.1:0").unwrap();
        client
            .set_read_timeout(Some(Duration::from_secs(1)))
            .unwrap();
        let peer = client.local_addr().unwrap();
        let mut state = builder()
            .local_private_key(secret)
            .unwrap()
            .build_initiator()
            .unwrap();
        let mut first = [11; 33];
        state.write_message(&[], &mut first[1..]).unwrap();
        gate.handshake(&server, peer, &first, now, false).unwrap();
        let mut second = [0; 97];
        assert_eq!(client.recv(&mut second).unwrap(), 97);
        state.read_message(&second[1..], &mut []).unwrap();
        let mut last = [13; 66];
        state.write_message(&[new as u8], &mut last[1..]).unwrap();
        gate.handshake(&server, peer, &last, now, false).unwrap();
        if new {
            assert_eq!(
                gate.link.as_ref().unwrap().code,
                fingerprint(state.get_handshake_hash())
            );
        }
        state.into_stateless_transport_mode().unwrap()
    }

    #[test]
    fn approval_persistence_authenticated_packets_and_revocation() {
        let path =
            std::env::temp_dir().join(format!("stickrelay-test-{}.keys", std::process::id()));
        let (tx, commands) = std::sync::mpsc::channel();
        let now = Instant::now();
        let mut gate = Pairing {
            trust: Trust::open(path.clone()).unwrap(),
            commands,
            hello: None,
            link: None,
            next_hello: now,
        };
        let keys = builder().generate_keypair().unwrap();
        let client = connect(&mut gate, &keys.private, now, true);
        let link = gate.link.as_ref().unwrap();
        let code = link.code.clone();
        let peer = link.peer;
        let server = UdpSocket::bind("127.0.0.1:0").unwrap();
        let packet = |counter: u64| {
            let mut frame = [14; 35];
            frame[1..9].copy_from_slice(&counter.to_le_bytes());
            client
                .write_message(counter, &encode_ping(9), &mut frame[9..])
                .unwrap();
            frame
        };
        tx.send("ALLOW stale".into()).unwrap();
        gate.tick(now).unwrap();
        assert!(
            gate.receive(&server, peer, &packet(1), now, false)
                .is_none()
        );
        tx.send(format!("ALLOW {code}")).unwrap();
        gate.tick(now).unwrap();
        assert!(
            gate.receive(&server, peer, &encode_ping(9), now, false)
                .is_none()
        );
        let mut invalid = packet(3);
        invalid[17] ^= 1;
        assert!(gate.receive(&server, peer, &invalid, now, false).is_none());
        assert_eq!(
            gate.receive(&server, peer, &packet(2), now, false),
            Some(Packet::Ping(9))
        );
        assert!(
            gate.receive(&server, peer, &packet(2), now, false)
                .is_none()
        );
        gate.trust = Trust::open(path.clone()).unwrap();
        let later = now + Duration::from_secs(5);
        gate.tick(later).unwrap();
        connect(&mut gate, &keys.private, later, false);
        assert!(gate.link.as_ref().unwrap().code.is_empty());
        assert!(gate.link.as_mut().unwrap().open(&packet(3)).is_none());
        tx.send(format!("FORGET {}", fingerprint(&keys.public)))
            .unwrap();
        gate.tick(later).unwrap();
        assert!(gate.link.is_none());
        gate.trust = Trust::open(path.clone()).unwrap();
        connect(
            &mut gate,
            &keys.private,
            later + Duration::from_secs(1),
            false,
        );
        assert!(gate.link.is_none());
        std::fs::remove_file(path).unwrap();
    }
}
