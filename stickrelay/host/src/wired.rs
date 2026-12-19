use std::io::{self, Read, Write};
use std::net::{Ipv4Addr, Ipv6Addr, SocketAddr, TcpListener, TcpStream, UdpSocket};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread::{self, JoinHandle};
use std::time::Duration;

use tilt_controller_host::protocol::{Packet, STATE_LEN, TIMESTAMP_LEN};

const IDLE: Duration = Duration::from_millis(1);
const FRAME_CAPACITY: usize = 1 + STATE_LEN;

pub fn start(port: u16, target: SocketAddr, stop: Arc<AtomicBool>) -> io::Result<JoinHandle<()>> {
    let listener = TcpListener::bind((Ipv4Addr::LOCALHOST, port))?;
    listener.set_nonblocking(true)?;
    thread::Builder::new()
        .name("controller-usb".into())
        .spawn(move || {
            while !stop.load(Ordering::Relaxed) {
                match listener.accept() {
                    Ok((stream, _)) => {
                        if let Err(error) = bridge(stream, target, &stop) {
                            eprintln!("USB link ended: {error}");
                        }
                    }
                    Err(error) if error.kind() == io::ErrorKind::WouldBlock => thread::sleep(IDLE),
                    Err(error) if error.kind() == io::ErrorKind::Interrupted => {}
                    Err(error) => {
                        eprintln!("USB listener stopped: {error}");
                        break;
                    }
                }
            }
        })
}

fn bridge(mut stream: TcpStream, target: SocketAddr, stop: &AtomicBool) -> io::Result<()> {
    stream.set_nonblocking(true)?;
    stream.set_nodelay(true)?;
    let bind = if target.is_ipv4() {
        SocketAddr::from((Ipv4Addr::UNSPECIFIED, 0))
    } else {
        SocketAddr::from((Ipv6Addr::UNSPECIFIED, 0))
    };
    let udp = UdpSocket::bind(bind)?;
    udp.connect(target)?;
    udp.set_nonblocking(true)?;

    // Each USB connection has its own loopback UDP socket. Both Android transports
    // therefore use the same session, packet validation, sequence and watchdog code.
    let mut incoming = [0; FRAME_CAPACITY];
    let mut received = 0;
    let mut needed = 1;
    let mut outgoing = [0; FRAME_CAPACITY];
    let (mut sent, mut ready) = (0, 0);

    while !stop.load(Ordering::Relaxed) {
        let mut did_work = false;
        for _ in 0..8 {
            match stream.read(&mut incoming[received..needed]) {
                Ok(0) => return Ok(()),
                Ok(size) => {
                    did_work = true;
                    received += size;
                    if needed == 1 {
                        let size = incoming[0] as usize;
                        if !matches!(size, STATE_LEN | TIMESTAMP_LEN) {
                            return Err(io::Error::new(
                                io::ErrorKind::InvalidData,
                                "invalid USB frame length",
                            ));
                        }
                        needed = 1 + size;
                    } else if received == needed {
                        let _ = udp.send(&incoming[1..needed]);
                        received = 0;
                        needed = 1;
                    }
                }
                Err(error) if error.kind() == io::ErrorKind::WouldBlock => break,
                Err(error) if error.kind() == io::ErrorKind::Interrupted => {}
                Err(error) => return Err(error),
            }
        }
        if sent == ready {
            match udp.recv(&mut outgoing[1..]) {
                Ok(size)
                    if matches!(
                        Packet::decode(&outgoing[1..1 + size]),
                        Some(Packet::Pong(_) | Packet::Rumble(_))
                    ) =>
                {
                    outgoing[0] = size as u8;
                    sent = 0;
                    ready = size + 1;
                }
                Ok(_) => {}
                Err(error)
                    if matches!(
                        error.kind(),
                        io::ErrorKind::WouldBlock | io::ErrorKind::Interrupted
                    ) => {}
                Err(error) => return Err(error),
            }
        }
        if sent < ready {
            match stream.write(&outgoing[sent..ready]) {
                Ok(0) => return Ok(()),
                Ok(size) => {
                    did_work = true;
                    sent += size;
                }
                Err(error)
                    if matches!(
                        error.kind(),
                        io::ErrorKind::WouldBlock | io::ErrorKind::Interrupted
                    ) => {}
                Err(error) => return Err(error),
            }
        }
        if !did_work {
            thread::sleep(IDLE);
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use tilt_controller_host::protocol::{encode_ping, encode_pong};

    #[test]
    fn usb_reassembles_a_split_ping_and_frames_the_pong() -> io::Result<()> {
        let udp = UdpSocket::bind((Ipv4Addr::LOCALHOST, 0))?;
        let timeout = Some(Duration::from_secs(2));
        udp.set_read_timeout(timeout)?;
        let listener = TcpListener::bind((Ipv4Addr::LOCALHOST, 0))?;
        let client = TcpStream::connect(listener.local_addr()?)?;
        client.set_read_timeout(timeout)?;
        let (stream, _) = listener.accept()?;
        let target = udp.local_addr()?;
        let stop = AtomicBool::new(false);
        thread::scope(|scope| {
            let worker = scope.spawn(|| bridge(stream, target, &stop));
            let verify = |mut client: TcpStream| -> io::Result<()> {
                let ping = encode_ping(u64::MAX - 1);
                client.write_all(&[TIMESTAMP_LEN as u8])?;
                client.write_all(&ping[..4])?;
                thread::sleep(Duration::from_millis(3));
                client.write_all(&ping[4..])?;
                let mut payload = [0; 64];
                let (size, peer) = udp.recv_from(&mut payload)?;
                assert_eq!(&payload[..size], &ping);
                let pong = encode_pong(u64::MAX - 1);
                udp.send_to(&pong, peer)?;
                let mut frame = [0; TIMESTAMP_LEN + 1];
                client.read_exact(&mut frame)?;
                assert_eq!(frame[0], TIMESTAMP_LEN as u8);
                assert_eq!(&frame[1..], &pong);
                Ok(())
            };
            let result = verify(client);
            stop.store(true, Ordering::Relaxed);
            result.and(worker.join().unwrap())
        })
    }
}
