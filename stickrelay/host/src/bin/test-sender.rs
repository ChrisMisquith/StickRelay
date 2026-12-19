#[cfg(windows)]
fn main() -> Result<(), Box<dyn std::error::Error>> {
    use std::f64::consts::TAU;
    use std::io::ErrorKind;
    use std::net::UdpSocket;
    use std::sync::Arc;
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::thread;
    use std::time::{Duration, Instant};
    use tilt_controller_host::protocol::{ControllerState, Packet, Rumble, encode_ping};

    const TICK: Duration = Duration::from_millis(5);
    const BUTTONS: [u16; 13] = [
        0x1000, 0x2000, 0x4000, 0x8000, 0x0005, 0x000a, 0x0100, 0x0200, 0x0040, 0x0080, 0x0010,
        0x0020, 0x0400,
    ];
    let mut port = 5555u16;
    let mut seconds = 10u32;
    let mut args = std::env::args().skip(1);
    while let Some(flag) = args.next() {
        match flag.as_str() {
            "--port" => port = args.next().ok_or("--port requires a UDP port")?.parse()?,
            "--seconds" => {
                seconds = args
                    .next()
                    .ok_or("--seconds requires a duration")?
                    .parse()?
            }
            "-h" | "--help" => {
                println!("Usage: test-sender [--port PORT] [--seconds SECONDS]");
                println!("Defaults: loopback UDP port 5555, 10 seconds at 200 Hz");
                return Ok(());
            }
            _ => return Err(format!("Unknown argument {flag}. Use --help.").into()),
        }
    }
    if port == 0 || seconds == 0 {
        return Err("Port and duration must be positive.".into());
    }

    let socket = UdpSocket::bind("127.0.0.1:0")?;
    socket.connect(("127.0.0.1", port))?;
    socket.set_nonblocking(true)?;
    let stop = Arc::new(AtomicBool::new(false));
    let signal = Arc::clone(&stop);
    ctrlc::set_handler(move || signal.store(true, Ordering::Relaxed))?;
    println!("Sending test input to 127.0.0.1:{port} at 200 Hz for {seconds}s.");

    let mut received = [0; 32];
    let mut rumble = Rumble::default();
    let mut pongs = 0u64;
    let mut notifications = 0u64;
    let mut sent = 0u64;
    let mut frame = 0u64;
    let start = Instant::now();
    let stop_at = start + Duration::from_secs(seconds.into());
    let mut next = start;

    while !stop.load(Ordering::Relaxed) && Instant::now() < stop_at {
        let elapsed = start.elapsed().as_secs_f64();
        let angle = TAU * elapsed / 3.0;
        let (ly, lx) = angle.sin_cos();
        let (ry, rx) = (-angle * 1.3).sin_cos();
        let trigger = (elapsed % 2.0 - 1.0).abs();
        let buttons = if frame % 60 < 20 {
            BUTTONS[(frame / 60 % BUTTONS.len() as u64) as usize]
        } else {
            0
        };
        let state = ControllerState {
            seq: frame as u16,
            buttons,
            lx: (lx * 30000.0).round() as i16,
            ly: (ly * 30000.0).round() as i16,
            rx: (rx * 24000.0).round() as i16,
            ry: (ry * 24000.0).round() as i16,
            lt: (trigger * 255.0).round() as u8,
            rt: ((1.0 - trigger) * 255.0).round() as u8,
        };
        match socket.send(&state.encode()) {
            Ok(_) => sent += 1,
            Err(error)
                if matches!(
                    error.kind(),
                    ErrorKind::WouldBlock
                        | ErrorKind::ConnectionReset
                        | ErrorKind::ConnectionRefused
                ) => {}
            Err(error) => return Err(error.into()),
        }
        if frame.is_multiple_of(10) {
            let _ = socket.send(&encode_ping(start.elapsed().as_micros() as u64));
        }
        for _ in 0..8 {
            let len = match socket.recv(&mut received) {
                Ok(len) => len,
                Err(error)
                    if matches!(
                        error.kind(),
                        ErrorKind::WouldBlock
                            | ErrorKind::ConnectionReset
                            | ErrorKind::ConnectionRefused
                    ) =>
                {
                    break;
                }
                Err(error) => return Err(error.into()),
            };
            match Packet::decode(&received[..len]) {
                Some(Packet::Pong(_)) => pongs += 1,
                Some(Packet::Rumble(event)) => {
                    notifications += 1;
                    rumble = event;
                }
                _ => {}
            }
        }

        frame += 1;
        next += TICK;
        let now = Instant::now();
        if next <= now {
            next = now + TICK;
        }
        thread::sleep(next.min(stop_at).saturating_duration_since(now));
    }
    println!(
        "Stopped after {sent} state packets, {pongs} pongs, {notifications} rumble packets (last {}/{}).",
        rumble.large_motor, rumble.small_motor
    );
    println!("The sender leaves the final report active so the host watchdog can be checked.");
    Ok(())
}

#[cfg(not(windows))]
fn main() {
    eprintln!("The local test sender targets the Windows gamepad receiver.");
    std::process::exit(1);
}
