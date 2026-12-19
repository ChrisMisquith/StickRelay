const VERSION: u8 = 1;
const STATE: u8 = 0x01;
const PING: u8 = 0x02;
const PONG: u8 = 0x03;
const RUMBLE: u8 = 0x04;
const PAIR: u8 = 0x05;
const DISCOVER: u8 = 0x07;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(u8)]
pub enum PairReply {
    Accepted = PONG,
    WrongPin = 0x06,
    Busy = 0x08,
}

impl PairReply {
    pub fn encode(self, nonce: u64) -> [u8; TIMESTAMP_LEN] {
        encode_timestamp(self as u8, nonce)
    }
}

pub const STATE_LEN: usize = 16;
pub const TIMESTAMP_LEN: usize = 10;
pub const RUMBLE_LEN: usize = 4;

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct ControllerState {
    pub seq: u16,
    pub buttons: u16,
    pub lx: i16,
    pub ly: i16,
    pub rx: i16,
    pub ry: i16,
    pub lt: u8,
    pub rt: u8,
}

impl ControllerState {
    pub fn encode(self) -> [u8; STATE_LEN] {
        let mut bytes = [0; STATE_LEN];
        bytes[0] = STATE;
        bytes[1] = VERSION;
        bytes[2..4].copy_from_slice(&self.seq.to_le_bytes());
        bytes[4..6].copy_from_slice(&self.buttons.to_le_bytes());
        bytes[6..8].copy_from_slice(&self.lx.to_le_bytes());
        bytes[8..10].copy_from_slice(&self.ly.to_le_bytes());
        bytes[10..12].copy_from_slice(&self.rx.to_le_bytes());
        bytes[12..14].copy_from_slice(&self.ry.to_le_bytes());
        bytes[14] = self.lt;
        bytes[15] = self.rt;
        bytes
    }
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Rumble {
    pub large_motor: u8,
    pub small_motor: u8,
}

impl Rumble {
    pub fn encode(self) -> [u8; RUMBLE_LEN] {
        [RUMBLE, VERSION, self.large_motor, self.small_motor]
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Packet {
    State(ControllerState),
    Discover(u64),
    Pair { nonce: u64, pin: u32 },
    Ping(u64),
    Pong(u64),
    Rumble(Rumble),
}

impl Packet {
    pub fn decode(bytes: &[u8]) -> Option<Self> {
        match bytes {
            [STATE, VERSION, data @ ..] if bytes.len() == STATE_LEN => {
                Some(Self::State(ControllerState {
                    seq: u16::from_le_bytes([data[0], data[1]]),
                    buttons: u16::from_le_bytes([data[2], data[3]]),
                    lx: i16::from_le_bytes([data[4], data[5]]),
                    ly: i16::from_le_bytes([data[6], data[7]]),
                    rx: i16::from_le_bytes([data[8], data[9]]),
                    ry: i16::from_le_bytes([data[10], data[11]]),
                    lt: data[12],
                    rt: data[13],
                }))
            }
            [PAIR, VERSION, data @ ..] if data.len() == 12 => Some(Self::Pair {
                nonce: u64::from_le_bytes(data[..8].try_into().ok()?),
                pin: u32::from_le_bytes(data[8..].try_into().ok()?),
            }),
            [kind @ (PING | PONG | DISCOVER), VERSION, data @ ..] => {
                let value = u64::from_le_bytes(data.try_into().ok()?);
                Some(match *kind {
                    PING => Self::Ping(value),
                    PONG => Self::Pong(value),
                    _ => Self::Discover(value),
                })
            }
            [RUMBLE, VERSION, large_motor, small_motor] => Some(Self::Rumble(Rumble {
                large_motor: *large_motor,
                small_motor: *small_motor,
            })),
            _ => None,
        }
    }
}

pub fn encode_ping(timestamp: u64) -> [u8; TIMESTAMP_LEN] {
    encode_timestamp(PING, timestamp)
}

pub fn encode_pong(timestamp: u64) -> [u8; TIMESTAMP_LEN] {
    encode_timestamp(PONG, timestamp)
}

fn encode_timestamp(kind: u8, timestamp: u64) -> [u8; TIMESTAMP_LEN] {
    let mut bytes = [0; TIMESTAMP_LEN];
    bytes[0] = kind;
    bytes[1] = VERSION;
    bytes[2..].copy_from_slice(&timestamp.to_le_bytes());
    bytes
}

pub fn is_newer_sequence(incoming: u16, last: u16) -> bool {
    (incoming.wrapping_sub(last) as i16) > 0
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn state_matches_little_endian_wire_bytes() {
        let state = ControllerState {
            seq: 0xfffe,
            buttons: 0xf7f5,
            lx: i16::MIN,
            ly: i16::MAX,
            rx: -16384,
            ry: 16384,
            lt: 128,
            rt: 255,
        };
        let bytes = [
            1, 1, 254, 255, 245, 247, 0, 128, 255, 127, 0, 192, 0, 64, 128, 255,
        ];
        assert_eq!(state.encode(), bytes);
        assert_eq!(Packet::decode(&bytes), Some(Packet::State(state)));
    }

    #[test]
    fn ping_pong_and_rumble_match_wire_bytes() {
        let timestamp = 0xf807_0605_0403_0201;
        let ping = [2, 1, 1, 2, 3, 4, 5, 6, 7, 248];
        let pong = [3, 1, 1, 2, 3, 4, 5, 6, 7, 248];
        let rumble = Rumble {
            large_motor: 255,
            small_motor: 128,
        };
        assert_eq!(encode_ping(timestamp), ping);
        assert_eq!(encode_pong(timestamp), pong);
        assert_eq!(rumble.encode(), [4, 1, 255, 128]);
        assert_eq!(Packet::decode(&ping), Some(Packet::Ping(timestamp)));
        assert_eq!(Packet::decode(&pong), Some(Packet::Pong(timestamp)));
        assert_eq!(
            Packet::decode(&[4, 1, 255, 128]),
            Some(Packet::Rumble(rumble))
        );
    }

    #[test]
    fn pairing_and_discovery_match_android_bytes() {
        let bytes = [5, 1, 1, 0, 0, 0, 0, 0, 0, 0, 64, 226, 1, 0];
        assert_eq!(
            Packet::decode(&bytes),
            Some(Packet::Pair {
                nonce: 1,
                pin: 123456
            })
        );
        assert_eq!(Packet::decode(&bytes[..13]), None);
        assert_eq!(
            Packet::decode(&[7, 1, 1, 0, 0, 0, 0, 0, 0, 0]),
            Some(Packet::Discover(1))
        );
        assert_eq!(PairReply::Accepted.encode(1), encode_pong(1));
        assert_eq!(
            PairReply::WrongPin.encode(1),
            [6, 1, 1, 0, 0, 0, 0, 0, 0, 0]
        );
        assert_eq!(PairReply::Busy.encode(1), [8, 1, 1, 0, 0, 0, 0, 0, 0, 0]);
    }

    #[test]
    fn rejects_wrong_types_versions_and_lengths() {
        let mut state = ControllerState::default().encode();
        assert_eq!(Packet::decode(&state[..15]), None);
        let mut oversized = [0; 17];
        oversized[..16].copy_from_slice(&state);
        assert_eq!(Packet::decode(&oversized), None);
        state[1] = 2;
        assert_eq!(Packet::decode(&state), None);
        state[0] = 99;
        state[1] = 1;
        assert_eq!(Packet::decode(&state), None);
        assert_eq!(Packet::decode(&[2, 1]), None);
        assert_eq!(Packet::decode(&[4, 1, 7, 8, 9]), None);
    }

    #[test]
    fn sequence_wraps_and_rejects_duplicates_and_half_range() {
        assert!(is_newer_sequence(0, 65535));
        assert!(is_newer_sequence(1, 65534));
        assert!(is_newer_sequence(32767, 0));
        assert!(!is_newer_sequence(65535, 0));
        assert!(!is_newer_sequence(42, 42));
        assert!(!is_newer_sequence(32768, 0));
    }
}
