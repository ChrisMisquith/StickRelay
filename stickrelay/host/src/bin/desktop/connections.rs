use super::{Desktop, enable, set_text, setup, show_error, wide};
use setup::{Usb, Wifi};
use std::net::{Ipv4Addr, UdpSocket};
use std::ptr::null;
use std::sync::mpsc::{self, Receiver};
use std::time::{Duration, Instant};
use windows_sys::Win32::UI::Shell::ShellExecuteW;
use windows_sys::Win32::UI::WindowsAndMessaging::*;
use windows_sys::core::w;

// Only one background check per transport may be running at a time.
struct Probe<T> {
    due: Instant,
    pending: Option<Receiver<T>>,
    last: Option<T>,
}

impl<T: Copy + Send + 'static> Probe<T> {
    fn new() -> Self {
        Self {
            due: Instant::now(),
            pending: None,
            last: None,
        }
    }

    fn poll(&mut self, now: Instant, check: fn() -> T, failed: T) -> Option<T> {
        if let Some(rx) = &self.pending {
            let value = match rx.try_recv() {
                Ok(status) => status,
                Err(mpsc::TryRecvError::Empty) => return None,
                Err(mpsc::TryRecvError::Disconnected) => failed,
            };
            self.pending = None;
            self.last = Some(value);
            return Some(value);
        }
        if now >= self.due {
            let (tx, rx) = mpsc::channel();
            self.pending = Some(rx);
            std::thread::spawn(move || {
                let _ = tx.send(check());
            });
        }
        None
    }
}

pub(super) struct Connections {
    wifi: Probe<Wifi>,
    usb: Probe<Usb>,
    usb_enabled: bool,
}

impl Connections {
    pub(super) fn new() -> Self {
        Self {
            wifi: Probe::new(),
            usb: Probe::new(),
            usb_enabled: false,
        }
    }

    pub(super) fn stop_usb(&mut self) {
        self.usb_enabled = false;
        self.usb = Probe::new();
    }
}

impl Desktop {
    fn open(&self, target: &str) {
        let file = wide(target);
        if unsafe {
            ShellExecuteW(
                self.window,
                w!("open"),
                file.as_ptr(),
                null(),
                null(),
                SW_SHOWNORMAL,
            )
        } as isize
            <= 32
        {
            show_error("Windows could not open the requested settings.");
        }
    }

    pub(super) fn wifi_action(&mut self) {
        match self.connections.wifi.last.unwrap_or(Wifi::Unknown) {
            Wifi::Public => self.open("ms-settings:network-status"),
            Wifi::Blocked => self.open("firewall.cpl"),
            Wifi::Missing => {
                let prompt = w!(
                    "Allow StickRelay to receive UDP port 5555 from the local subnet on Private networks only? Windows will request administrator approval. Only use this on networks you trust."
                );
                if unsafe {
                    MessageBoxW(
                        self.window,
                        prompt,
                        w!("Set up Wi-Fi"),
                        MB_YESNO | MB_DEFBUTTON2 | MB_ICONQUESTION,
                    )
                } != IDYES
                {
                    return;
                }
                let Ok(exe) = std::env::current_exe() else {
                    return;
                };
                let path = exe.with_file_name("tilt-controller-host.exe");
                if !path.is_file() {
                    show_error("Keep both StickRelay executables together.");
                    return;
                }
                let mut system = [0u16; 512];
                let len = unsafe {
                    windows_sys::Win32::System::SystemInformation::GetSystemDirectoryW(
                        system.as_mut_ptr(),
                        system.len() as u32,
                    )
                } as usize;
                if len == 0 || len >= system.len() {
                    show_error("Windows system folder unavailable.");
                    return;
                }
                let netsh = wide(&format!(
                    "{}\\netsh.exe",
                    String::from_utf16_lossy(&system[..len])
                ));
                let args = wide(&format!(
                    r#"advfirewall firewall add rule name="StickRelay Wi-Fi (Private UDP 5555)" dir=in action=allow program="{}" protocol=UDP localport=5555 remoteip=LocalSubnet profile=private enable=yes"#,
                    path.display()
                ));
                // Only elevate the system firewall utility with the fixed rule above.
                if unsafe {
                    ShellExecuteW(
                        self.window,
                        w!("runas"),
                        netsh.as_ptr(),
                        args.as_ptr(),
                        null(),
                        SW_HIDE,
                    )
                } as isize
                    <= 32
                {
                    set_text(
                        self.wifi_note,
                        "Setup cancelled or denied. Choose Allow Wi-Fi to retry, or use USB.",
                    );
                    return;
                }
                set_text(self.wifi_note, "Checking the Private network rule…");
                enable(self.wifi, false);
            }
            _ => self.refresh_address(),
        }
        self.connections.wifi.due = Instant::now() + Duration::from_secs(2);
    }

    pub(super) fn usb_action(&mut self) {
        if self.connections.usb.last == Some(Usb::Missing) && setup::adb_path().is_none() {
            self.open("https://developer.android.com/tools/releases/platform-tools");
        } else {
            self.connections.usb_enabled = true;
            self.connections.usb.due = Instant::now();
            set_text(self.usb_note, "Checking USB cable and phone authorization…");
        }
    }

    pub(super) fn refresh_connections(&mut self) {
        self.refresh_address();
        self.connections.wifi.due = Instant::now();
        self.connections.usb.due = Instant::now();
    }

    pub(super) fn setup_tick(&mut self) {
        let now = Instant::now();
        if let Some(status) = self
            .connections
            .wifi
            .poll(now, setup::check_wifi, Wifi::Unknown)
        {
            self.connections.wifi.due = now + Duration::from_secs(20);
            self.refresh_address();
            set_text(self.wifi_note, status.message());
            set_text(
                self.wifi,
                match status {
                    Wifi::Public => "Network settings",
                    Wifi::Blocked => "Firewall settings",
                    Wifi::Missing => "Allow Wi-Fi",
                    _ => "Check Wi-Fi",
                },
            );
            enable(self.wifi, true);
        }
        if !self.connections.usb_enabled || self.stopping {
            return;
        }
        if let Some(status) = self.connections.usb.poll(now, setup::usb, Usb::Error) {
            self.connections.usb.due =
                now + Duration::from_secs(if status == Usb::Ready { 5 } else { 2 });
            self.connections.usb_enabled =
                !matches!(status, Usb::Error | Usb::Conflict | Usb::Missing);
            set_text(self.usb_note, status.message());
            set_text(
                self.usb,
                match status {
                    Usb::Missing => "Get USB tools",
                    Usb::Ready => "Check USB",
                    _ => "Retry USB",
                },
            );
            enable(self.usb, true);
        }
    }

    pub(super) fn refresh_address(&self) {
        // A UDP connect selects the Windows route and local IP without sending a packet.
        let address = UdpSocket::bind((Ipv4Addr::UNSPECIFIED, 0)).and_then(|socket| {
            socket.connect((Ipv4Addr::new(192, 0, 2, 1), 9))?;
            socket.local_addr().map(|local| local.ip())
        });
        match address {
            Ok(ip) => set_text(self.address, &ip.to_string()),
            Err(_) => set_text(self.address, "Unavailable"),
        }
        enable(self.copy, address.is_ok());
    }
}
