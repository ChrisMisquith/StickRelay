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
        let status = self.connections.wifi.last.unwrap_or(Wifi::Unknown);
        match status {
            Wifi::Blocked => self.open("firewall.cpl"),
            Wifi::Public | Wifi::Device | Wifi::Missing => {
                let (prompt, rule) = match status {
                    Wifi::Public => {
                        let Some((pc, phone)) = device_ips(&field(self.address), &field(self.android_ip)) else {
                            show_error("Enter a different local IPv4 address from the Android PC screen. Use USB if either address is not private.");
                            return;
                        };
                        (format!("Allow StickRelay UDP 5555 from {phone} to {pc} on Public Wi-Fi? Only use a trusted network. This persists until removed. IP addresses may be reassigned. Windows will ask for approval."),
                        format!(r#"add rule name="{}" action=allow enable=yes localip={pc} remoteip={phone} profile=public interfacetype=wireless"#, setup::DEVICE_RULE))
                    }
                    Wifi::Device => (
                        "Remove this receiver's StickRelay Public Wi-Fi device rule? Saved pairings will stay intact.".into(),
                        format!(r#"delete rule name="{}" profile=public"#, setup::DEVICE_RULE)),
                    _ => ("Allow StickRelay UDP 5555 from the local subnet on Private networks? Only allow this on trusted networks. Windows will ask for approval.".into(),
                        r#"add rule name="StickRelay Wi-Fi (Private UDP 5555)" action=allow enable=yes remoteip=LocalSubnet profile=private"#.into()),
                };
                if unsafe {
                    MessageBoxW(
                        self.window,
                        wide(&prompt).as_ptr(),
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
                    r#"advfirewall firewall {rule} dir=in program="{}" protocol=UDP localport=5555"#,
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
                        "Setup cancelled or denied. Retry, or use USB.",
                    );
                    return;
                }
                set_text(self.wifi_note, "Checking the firewall rule…");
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
            unsafe {
                ShowWindow(
                    self.android_ip,
                    if status == Wifi::Public {
                        SW_SHOW
                    } else {
                        SW_HIDE
                    },
                );
            }
            set_text(self.wifi_note, status.message());
            set_text(
                self.wifi,
                match status {
                    Wifi::Public => "Allow device",
                    Wifi::Device => "Remove rule",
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

fn field(hwnd: windows_sys::Win32::Foundation::HWND) -> String {
    let mut buffer = [0; 64];
    let len = unsafe { GetWindowTextW(hwnd, buffer.as_mut_ptr(), buffer.len() as i32) };
    String::from_utf16_lossy(&buffer[..len as usize])
}

// Only parsed, canonical, single IPv4 addresses reach the elevated firewall utility.
fn device_ips(local: &str, remote: &str) -> Option<(Ipv4Addr, Ipv4Addr)> {
    let pc = local.parse::<Ipv4Addr>().ok()?;
    let phone = remote.trim().parse::<Ipv4Addr>().ok()?;
    (pc.is_private() && phone.is_private() && pc != phone).then_some((pc, phone))
}

#[test]
fn firewall_accepts_only_individual_private_addresses() {
    let pc = "192.168.0.2";
    for invalid in [
        "",
        pc,
        "1.1.1.1",
        "127.0.0.1",
        "LocalSubnet",
        "10.0.0.0/8",
        "10.0.0.2 profile=any",
    ] {
        assert!(device_ips(pc, invalid).is_none());
    }
    assert!(device_ips(pc, "192.168.0.3").is_some());
}
