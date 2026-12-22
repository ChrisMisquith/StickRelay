use std::error::Error;
use std::io::{self, BufRead, Write};
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr, UdpSocket};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};

use crate::wired;
use tilt_controller_host::protocol::{ControllerState, Rumble};
use tilt_controller_host::receiver::{self, Gamepad};
use vigem_rust::{
    BusError, Client, ClientError, NotificationReceiver, TargetHandle, TryRecvError, X360Button,
    X360Notification, X360Report, Xbox360,
};

struct VirtualPad {
    target: TargetHandle<Xbox360>,
    notifications: NotificationReceiver<X360Notification>,
}

impl Gamepad for VirtualPad {
    fn update(&mut self, state: ControllerState) -> io::Result<bool> {
        let report = X360Report {
            buttons: X360Button::from_bits_truncate(state.buttons),
            left_trigger: state.lt,
            right_trigger: state.rt,
            thumb_lx: state.lx,
            thumb_ly: state.ly,
            thumb_rx: state.rx,
            thumb_ry: state.ry,
        };
        match self.target.update(&report) {
            Ok(()) => Ok(true),
            Err(ClientError::Bus(BusError::TargetNotReady { .. })) => Ok(false),
            Err(error) => Err(io::Error::other(error)),
        }
    }

    fn poll_rumble(&mut self) -> io::Result<Option<Rumble>> {
        match self.notifications.try_recv() {
            Ok(event) => Ok(Some(Rumble {
                large_motor: event.large_motor,
                small_motor: event.small_motor,
            })),
            Err(TryRecvError::Empty) => Ok(None),
            Err(error) => Err(io::Error::other(error)),
        }
    }
}

pub fn run() -> Result<(), Box<dyn Error>> {
    if std::env::args().nth(1).as_deref() == Some("--gui-child") {
        let stop = Arc::new(AtomicBool::new(false));
        let signal = Arc::clone(&stop);
        let (commands, input) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            for line in io::stdin().lock().lines().map_while(Result::ok) {
                if commands.send(line).is_err() {
                    break;
                }
            }
            signal.store(true, Ordering::Relaxed);
        });
        let result = run_receiver(Ipv4Addr::UNSPECIFIED.into(), 5555, stop, Some(input));
        if let Err(error) = &result {
            let _ = writeln!(io::stdout().lock(), "ERROR\t{error}");
        }
        return result;
    }

    let mut bind = IpAddr::V4(Ipv4Addr::LOCALHOST);
    let mut port = 5555u16;
    let mut args = std::env::args().skip(1);
    while let Some(flag) = args.next() {
        match flag.as_str() {
            "--bind" => {
                bind = args
                    .next()
                    .ok_or("--bind requires an IP address")?
                    .parse()?
            }
            "--port" => port = args.next().ok_or("--port requires a UDP port")?.parse()?,
            "-h" | "--help" => {
                println!("Usage: tilt-controller-host [--bind IP] [--port PORT]");
                println!("Defaults: --bind 127.0.0.1 --port 5555");
                return Ok(());
            }
            _ => return Err(format!("Unknown argument {flag}. Use --help.").into()),
        }
    }
    if port == 0 {
        return Err("UDP port must be between 1 and 65535".into());
    }
    let stop = Arc::new(AtomicBool::new(false));
    let signal = Arc::clone(&stop);
    ctrlc::set_handler(move || signal.store(true, Ordering::Relaxed))?;
    run_receiver(bind, port, stop, None)
}

fn run_receiver(
    bind: IpAddr,
    port: u16,
    stop: Arc<AtomicBool>,
    commands: Option<std::sync::mpsc::Receiver<String>>,
) -> Result<(), Box<dyn Error>> {
    let gui = commands.is_some();
    let pairing = commands
        .map(tilt_controller_host::pairing::Pairing::new)
        .transpose()?;
    let socket = UdpSocket::bind((bind, port)).map_err(|error| {
        format!("Could not open UDP port {port}. Close any other receiver and try again. {error}")
    })?;
    let client = Client::connect().map_err(|error| {
        format!("Unable to connect to ViGEmBus. Check that ViGEmBus 1.22.0 is installed. {error}")
    })?;
    let target = client.new_x360_target().plug()?.wait_for_ready()?;
    let notifications = target.register_notification()?;
    let mut pad = VirtualPad {
        target,
        notifications,
    };
    // ViGEm can start with off-center axes and ignore identical zero reports.
    // Change one axis by its smallest step, then center it before announcing READY.
    for lx in [1, 0] {
        let state = ControllerState {
            lx,
            ..Default::default()
        };
        let deadline = std::time::Instant::now() + std::time::Duration::from_secs(1);
        while !pad.update(state)? {
            if std::time::Instant::now() >= deadline {
                return Err("Virtual controller did not become ready.".into());
            }
            std::thread::sleep(std::time::Duration::from_millis(5));
        }
    }
    let udp_target = SocketAddr::new(
        if bind.is_unspecified() {
            if bind.is_ipv4() {
                Ipv4Addr::LOCALHOST.into()
            } else {
                Ipv6Addr::LOCALHOST.into()
            }
        } else {
            bind
        },
        port,
    );
    let usb = match wired::start(port, udp_target, Arc::clone(&stop)) {
        Ok(thread) => Some(thread),
        Err(error) => {
            eprintln!("USB unavailable on TCP port {port}: {error}");
            None
        }
    };
    if gui {
        let _ = writeln!(io::stdout().lock(), "READY\t{}", usb.is_some());
    } else {
        println!(
            "Xbox 360 controller ready | UDP {} | Ctrl+C to unplug",
            socket.local_addr()?
        );
        if usb.is_some() {
            println!("USB available | adb reverse tcp:{port} tcp:{port}");
        }
    }
    let result = receiver::run(&socket, &mut pad, &stop, pairing, |status| {
        if gui {
            let _ = writeln!(
                io::stdout().lock(),
                "STATUS\t{}\t{}\t{:.0}\t{}",
                status.watchdog,
                status
                    .peer
                    .map(|peer| peer.ip())
                    .map_or_else(String::new, |peer| peer.to_string()),
                status.hz,
                status.stale_drops
            );
        } else {
            println!("{status}");
        }
    });

    stop.store(true, Ordering::Relaxed);
    if let Some(thread) = usb {
        let _ = thread.join();
    }
    let _ = pad.update(ControllerState::default());
    drop(pad.notifications);
    let unplugged = pad.target.unplug();
    result?;
    unplugged?;
    if !gui {
        println!("Virtual Xbox 360 controller unplugged.");
    }
    Ok(())
}
