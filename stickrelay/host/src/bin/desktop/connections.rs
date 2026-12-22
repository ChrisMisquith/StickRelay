#[path = "repair.rs"]
mod repair;
use super::{Desktop, confirm, enable, set_text, setup, show_error, wide};
use repair::Repair;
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

    fn poll(
        &mut self,
        now: Instant,
        check: impl FnOnce() -> T + Send + 'static,
        failed: T,
    ) -> Option<T> {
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
    repair: Option<Repair>,
    usb: Probe<Usb>,
    usb_enabled: bool,
    manual_usb: bool,
}

impl Connections {
    pub(super) fn new() -> Self {
        Self {
            wifi: Probe::new(),
            repair: None,
            usb: Probe::new(),
            usb_enabled: false,
            manual_usb: false,
        }
    }

    pub(super) fn stop_usb(&mut self) {
        self.usb_enabled = false;
        self.manual_usb = false;
        self.usb = Probe::new();
    }
}

enum FirewallChange {
    Rule(String),
    Repair(Option<(Ipv4Addr, Ipv4Addr)>),
}

fn system_directory() -> Option<String> {
    let mut buffer = [0u16; 512];
    let len = unsafe {
        windows_sys::Win32::System::SystemInformation::GetSystemDirectoryW(
            buffer.as_mut_ptr(),
            buffer.len() as u32,
        )
    } as usize;
    (0 < len && len < buffer.len()).then(|| String::from_utf16_lossy(&buffer[..len]))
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
        if self.connections.repair.is_some() {
            return;
        }
        let status = self.connections.wifi.last.unwrap_or(Wifi::Unknown);
        let (prompt, change) = match status {
            Wifi::Blocked => {
                self.open("firewall.cpl");
                self.schedule_wifi_check();
                return;
            }
            Wifi::Public | Wifi::Repairable => {
                let Some((pc, phone)) = device_ips(&field(self.address), &field(self.android_ip)) else {
                    show_error("Enter a different local IPv4 address from the Android PC screen. Use USB if either address is not private.");
                    return;
                };
                let question = format!("Allow StickRelay from {phone} to {pc} on Public Wi-Fi (UDP 5555)?");
                if status == Wifi::Repairable {
                    (
                        format!("{question}\n\nWindows will exclude {phone} from this receiver's automatic UDP block. Only continue on trusted Wi-Fi. Addresses can be reassigned. Use Remove rule to undo this change."),
                        FirewallChange::Repair(Some((pc, phone))),
                    )
                } else {
                    (
                        format!("{question}\n\nOnly use a trusted network. This persists until removed. IP addresses may be reassigned. Windows will ask for approval."),
                        FirewallChange::Rule(format!(r#"add rule name="{}" action=allow enable=yes localip={pc} remoteip={phone} profile=public interfacetype=wireless"#, setup::DEVICE_RULE)),
                    )
                }
            }
            Wifi::Repaired => (
                "Restore the original Windows UDP block and remove this device rule? Saved pairings will stay intact.".into(),
                FirewallChange::Repair(None),
            ),
            Wifi::Device => (
                "Remove this receiver's StickRelay Public Wi-Fi device rule? Saved pairings will stay intact.".into(),
                FirewallChange::Rule(format!(r#"delete rule name="{}" profile=public"#, setup::DEVICE_RULE)),
            ),
            Wifi::Missing => (
                "Allow StickRelay UDP 5555 from the local subnet on Private networks? Only allow this on trusted networks. Windows will ask for approval.".into(),
                FirewallChange::Rule(r#"add rule name="StickRelay Wi-Fi (Private UDP 5555)" action=allow enable=yes remoteip=LocalSubnet profile=private"#.into()),
            ),
            _ => {
                self.refresh_address();
                self.schedule_wifi_check();
                return;
            }
        };
        if confirm(self.window, "Set up Wi-Fi", &prompt) {
            self.apply_firewall_change(change);
        }
    }

    fn schedule_wifi_check(&mut self) {
        self.connections.wifi.due = Instant::now() + Duration::from_secs(2);
    }

    fn apply_firewall_change(&mut self, change: FirewallChange) {
        let Ok(exe) = std::env::current_exe() else {
            return;
        };
        let path = exe.with_file_name("tilt-controller-host.exe");
        if !path.is_file() {
            show_error("Keep both StickRelay executables together.");
            return;
        }
        let Some(system) = system_directory() else {
            show_error("Windows system folder unavailable.");
            return;
        };
        const CANCELLED: &str = "Setup cancelled or denied. Retry, or use USB.";
        match change {
            FirewallChange::Repair(ips) => {
                let Some(repair) = Repair::start(self.window, &system, &path, ips) else {
                    set_text(self.wifi_note, CANCELLED);
                    return;
                };
                self.connections.repair = Some(repair);
                self.connections.wifi = Probe::new();
                set_text(self.wifi_note, "Updating the StickRelay firewall rule…");
            }
            FirewallChange::Rule(rule) => {
                let netsh = wide(&format!(r"{system}\netsh.exe"));
                let args = wide(&format!(
                    r#"advfirewall firewall {rule} dir=in program="{}" protocol=UDP localport=5555"#,
                    path.display()
                ));
                let result = unsafe {
                    ShellExecuteW(
                        self.window,
                        w!("runas"),
                        netsh.as_ptr(),
                        args.as_ptr(),
                        null(),
                        SW_HIDE,
                    )
                };
                if result as isize <= 32 {
                    set_text(self.wifi_note, CANCELLED);
                    return;
                }
                set_text(self.wifi_note, "Checking the firewall rule…");
                self.schedule_wifi_check();
            }
        }
        enable(self.wifi, false);
    }

    pub(super) fn usb_action(&mut self) {
        if self.connections.usb.last == Some(Usb::Missing) && setup::adb_path(true).is_none() {
            self.open("https://developer.android.com/tools/releases/platform-tools");
        } else {
            self.start_usb(true);
        }
    }

    pub(super) fn start_usb(&mut self, manual: bool) {
        // Only search PATH after the user explicitly asks for a USB check.
        self.connections.manual_usb = manual;
        self.connections.usb_enabled = true;
        self.connections.usb.due = Instant::now();
        set_text(self.usb_note, "Checking USB cable and phone authorization…");
        enable(self.usb, false);
    }

    pub(super) fn refresh_connections(&mut self) {
        self.refresh_address();
        self.connections.wifi.due = Instant::now();
        self.connections.usb.due = Instant::now();
    }

    pub(super) fn setup_tick(&mut self) {
        let now = Instant::now();
        self.wifi_tick(now);
        if !self.connections.usb_enabled || self.stopping {
            return;
        }
        let manual = self.connections.manual_usb;
        if let Some(status) = self
            .connections
            .usb
            .poll(now, move || setup::usb(manual), Usb::Error)
        {
            self.connections.usb.due =
                now + Duration::from_secs(if status == Usb::Ready { 5 } else { 2 });
            self.connections.usb_enabled =
                !matches!(status, Usb::Error | Usb::Conflict | Usb::Missing);
            let path_available =
                status == Usb::Missing && !manual && setup::adb_path(true).is_some();
            set_text(
                self.usb_note,
                if path_available {
                    "Android tools found on PATH. Select Check USB to use them."
                } else {
                    status.message()
                },
            );
            set_text(
                self.usb,
                match status {
                    Usb::Missing if !path_available => "Get USB tools",
                    Usb::Ready | Usb::Retry | Usb::Missing => "Check USB",
                    _ => "Retry USB",
                },
            );
            enable(self.usb, true);
        }
    }

    fn wifi_tick(&mut self, now: Instant) {
        if let Some(repair) = &self.connections.repair {
            let Some(code) = repair.result() else { return };
            self.connections.repair = None;
            if code != 0 {
                show_error(match code {
                    2 => {
                        "No matching automatic block. Review the receiver's firewall rules or use USB."
                    }
                    3 => "Check that both addresses are on the same Public Wi-Fi and try again.",
                    _ => "Windows could not update the firewall. Check the rules or use USB.",
                });
            }
            self.connections.wifi.due = now;
        }
        if let Some(status) = self
            .connections
            .wifi
            .poll(now, setup::check_wifi, Wifi::Unknown)
        {
            self.connections.wifi.due = now + Duration::from_secs(20);
            self.refresh_address();
            self.show_android_ip();
            set_text(self.wifi_note, status.message());
            set_text(
                self.wifi,
                match status {
                    Wifi::Public => "Allow device",
                    Wifi::Repairable => "Fix Wi-Fi",
                    Wifi::Device | Wifi::Repaired => "Remove rule",
                    Wifi::Blocked => "Firewall settings",
                    Wifi::Missing => "Allow Wi-Fi",
                    _ => "Check Wi-Fi",
                },
            );
            enable(self.wifi, true);
        }
    }

    pub(super) fn show_android_ip(&self) {
        let visible = self.expanded
            && matches!(
                self.connections.wifi.last,
                Some(Wifi::Public | Wifi::Repairable)
            );
        unsafe {
            ShowWindow(self.android_ip, if visible { SW_SHOW } else { SW_HIDE });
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
