use crate::protocol::PairReply;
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
        code: u32,
        now: Instant,
        busy: bool,
    ) -> Option<PairReply> {
        if now < self.next_attempt {
            return None;
        }
        if code != self.pin {
            self.next_attempt = now + Duration::from_millis(500);
            return Some(PairReply::WrongPin);
        }
        if busy {
            return Some(PairReply::Busy);
        }
        self.refresh(peer, now);
        Some(PairReply::Accepted)
    }
}

#[test]
fn checks_code_address_expiry_busy_and_rate_limit() {
    let mut gate = Pairing::new(123456);
    let now = Instant::now();
    let peer = "192.168.0.2:1111".parse().unwrap();
    let other = "192.168.0.2:1112".parse().unwrap();
    assert!(gate.allows("127.0.0.1:1234".parse().unwrap(), now));
    assert_eq!(gate.request(peer, 0, now, false), Some(PairReply::WrongPin));
    assert!(!gate.allows(peer, now));
    assert!(gate.request(peer, 123456, now, false).is_none());
    let later = now + Duration::from_secs(1);
    assert_eq!(
        gate.request(peer, 123456, later, true),
        Some(PairReply::Busy)
    );
    assert!(!gate.allows(peer, later));
    assert_eq!(
        gate.request(peer, 123456, later, false),
        Some(PairReply::Accepted)
    );
    assert!(gate.allows(peer, later));
    assert!(!gate.allows(other, later));
    assert!(!gate.allows(peer, later + Duration::from_secs(3)));
}
