use std::net::SocketAddr;
use std::time::{Duration, Instant};

// A convenience gate for trusted LANs, not encryption. USB arrives over loopback.
pub(crate) struct Pairing {
    pin: u32,
    allowed: Option<(SocketAddr, Instant)>,
    next_attempt: Instant,
}

impl Pairing {
    pub fn new(pin: u32) -> Self {
        Self {
            pin,
            allowed: None,
            next_attempt: Instant::now(),
        }
    }

    pub fn allows(&self, peer: SocketAddr, now: Instant) -> bool {
        peer.ip().is_loopback()
            || self
                .allowed
                .is_some_and(|(addr, until)| addr == peer && now < until)
    }

    pub fn refresh(&mut self, peer: SocketAddr, now: Instant) {
        if !peer.ip().is_loopback() {
            self.allowed = Some((peer, now + Duration::from_secs(3)));
        }
    }

    pub fn request(
        &mut self,
        peer: SocketAddr,
        bytes: &[u8],
        now: Instant,
        busy: bool,
    ) -> Option<[u8; 10]> {
        if bytes.len() != 14 || bytes[..2] != [5, 1] || now < self.next_attempt {
            return None;
        }
        let mut reply = [0u8; 10];
        reply[1..].copy_from_slice(&bytes[1..10]);
        let code = u32::from_le_bytes(bytes[10..14].try_into().ok()?);
        reply[0] = if code != self.pin {
            self.next_attempt = now + Duration::from_millis(500);
            6
        } else if busy {
            8
        } else {
            self.refresh(peer, now);
            3
        };
        Some(reply)
    }
}

#[test]
fn checks_code_address_expiry_busy_and_rate_limit() {
    let mut gate = Pairing::new(123456);
    let now = Instant::now();
    let peer = "192.168.0.2:1111".parse().unwrap();
    let other = "192.168.0.2:1112".parse().unwrap();
    assert!(gate.allows("127.0.0.1:1234".parse().unwrap(), now));
    let mut packet = [5, 1, 1, 2, 3, 4, 5, 6, 7, 8, 0, 0, 0, 0];
    assert_eq!(gate.request(peer, &packet, now, false).unwrap()[0], 6);
    assert!(!gate.allows(peer, now));
    packet[10..].copy_from_slice(&123456_u32.to_le_bytes());
    assert!(gate.request(peer, &packet, now, false).is_none());
    let later = now + Duration::from_secs(1);
    assert_eq!(gate.request(peer, &packet, later, true).unwrap()[0], 8);
    assert!(!gate.allows(peer, later));
    assert_eq!(
        gate.request(peer, &packet, later, false).unwrap(),
        [3, 1, 1, 2, 3, 4, 5, 6, 7, 8]
    );
    assert!(gate.allows(peer, later));
    assert!(!gate.allows(other, later));
    assert!(!gate.allows(peer, later + Duration::from_secs(3)));
}
