use std::env;
use std::os::windows::process::CommandExt;
use std::path::{Path, PathBuf};
use std::process::Command;
use windows::Networking::Connectivity::NetworkInformation;
use windows::Win32::NetworkManagement::WindowsFirewall::*;
use windows::Win32::Networking::NetworkListManager::*;
use windows::Win32::System::{Com::*, Ole::IEnumVARIANT, Variant::VARIANT, WinRT::*};
use windows::core::{Interface, Result};
use windows_sys::Win32::System::Threading::CREATE_NO_WINDOW;

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Wifi {
    Public,
    Device,
    Managed,
    Missing,
    Blocked,
    Repairable,
    Repaired,
    Ready,
    Unknown,
}

impl Wifi {
    pub fn message(self) -> &'static str {
        match self {
            Self::Public => {
                "Public Wi-Fi. Enter the Android IP from PC → Advanced. Only allow trusted networks."
            }
            Self::Device => {
                "Public Wi-Fi rule saved. Enter the PC address on Android. Remove the rule if either IP changes."
            }
            Self::Managed => "Managed network. Ask your administrator about UDP 5555 or use USB.",
            Self::Missing => {
                "Private network. Click Allow Wi-Fi once to connect from your local subnet, or use USB."
            }
            Self::Repairable => {
                "Enter the Android IP from PC → Advanced below Fix Wi-Fi. Use only on trusted Wi-Fi."
            }
            Self::Repaired => {
                "Device rule saved. Enter this PC address on Android. Remove the rule if either IP changes."
            }
            Self::Blocked => {
                "Windows blocks this receiver. Review its inbound UDP rules in Firewall or use USB."
            }
            Self::Ready => "Wi-Fi allowed. For a new controller, compare codes under Review pair.",
            Self::Unknown => {
                "Could not check the network. Join the same trusted Wi-Fi and retry. USB also works offline."
            }
        }
    }
}

pub const DEVICE_RULE: &str = "StickRelay Wi-Fi (Public device UDP 5555)";

pub fn check_wifi() -> Wifi {
    // All COM objects live on this worker thread and drop before RoUninitialize.
    unsafe {
        if RoInitialize(RO_INIT_MULTITHREADED).is_err() {
            return Wifi::Unknown;
        }
        let result = inspect();
        RoUninitialize();
        result.unwrap_or(Wifi::Unknown)
    }
}

fn inspect() -> Result<Wifi> {
    let profile = NetworkInformation::GetInternetConnectionProfile()?;
    let id = profile.NetworkAdapter()?.NetworkAdapterId()?;
    // SAFETY: caller initialized WinRT on this thread. Each enumeration reads one item.
    unsafe {
        let manager: INetworkListManager = CoCreateInstance(&NetworkListManager, None, CLSCTX_ALL)?;
        let list = manager.GetNetworkConnections()?;
        let public;
        loop {
            let mut entry = [None];
            list.Next(&mut entry, None)?;
            let Some(conn) = entry[0].take() else {
                return Ok(Wifi::Unknown);
            };
            if conn.GetAdapterId()? == id {
                match conn.GetNetwork()?.GetCategory()? {
                    NLM_NETWORK_CATEGORY_PUBLIC if profile.IsWlanConnectionProfile()? => {
                        public = true;
                        break;
                    }
                    NLM_NETWORK_CATEGORY_PUBLIC => return Ok(Wifi::Unknown),
                    NLM_NETWORK_CATEGORY_PRIVATE => {
                        public = false;
                        break;
                    }
                    _ => return Ok(Wifi::Managed),
                }
            }
        }
        let policy: INetFwPolicy2 = CoCreateInstance(&NetFwPolicy2, None, CLSCTX_ALL)?;
        let rules: IEnumVARIANT = policy.Rules()?._NewEnum()?.cast()?;
        let Ok(exe) = env::current_exe() else {
            return Ok(Wifi::Unknown);
        };
        let host = exe.with_file_name("tilt-controller-host.exe");
        let profile = if public {
            NET_FW_PROFILE2_PUBLIC
        } else {
            NET_FW_PROFILE2_PRIVATE
        };
        let mut blocked = false;
        let mut status = if public { Wifi::Public } else { Wifi::Missing };
        loop {
            let mut value = [VARIANT::default()];
            let mut count = 0;
            rules.Next(&mut value, &mut count).ok()?;
            if count == 0 {
                return Ok(match (blocked, status) {
                    (_, Wifi::Repaired) => Wifi::Repaired,
                    (true, Wifi::Public) => Wifi::Repairable,
                    (true, _) => Wifi::Blocked,
                    _ => status,
                });
            }
            let rule: INetFwRule = IDispatch::try_from(&value[0])?.cast()?;
            if !rule
                .ApplicationName()
                .unwrap_or_default()
                .to_string()
                .eq_ignore_ascii_case(&host.to_string_lossy())
                || !rule.Enabled()?.as_bool()
                || rule.Direction()? != NET_FW_RULE_DIR_IN
                || rule.Profiles()? & profile.0 == 0
                || !matches!(rule.Protocol()?, 17 | 256)
            {
                continue;
            }
            let ports = rule.LocalPorts().unwrap_or_default().to_string();
            if !ports.is_empty() && !ports.split(',').any(|p| matches!(p.trim(), "*" | "5555")) {
                continue;
            }
            if rule.Action()? == NET_FW_ACTION_BLOCK {
                blocked = true;
                continue;
            }
            if public && rule.Name()? == "StickRelay Wi-Fi (repaired device UDP 5555)" {
                status = Wifi::Repaired;
            } else if status == Wifi::Repaired {
                continue;
            } else if public && rule.Name()? == DEVICE_RULE {
                status = Wifi::Device;
            } else if status != Wifi::Device {
                status = Wifi::Ready;
            }
        }
    }
}

pub fn adb_path(include_path: bool) -> Option<PathBuf> {
    let mut paths = Vec::new();
    if let Ok(exe) = env::current_exe() {
        paths.push(exe.with_file_name("platform-tools").join("adb.exe"));
    }
    for var in ["ANDROID_HOME", "ANDROID_SDK_ROOT"] {
        if let Some(root) = env::var_os(var) {
            paths.push(PathBuf::from(root).join("platform-tools/adb.exe"));
        }
    }
    if let Some(local) = env::var_os("LOCALAPPDATA") {
        paths.push(PathBuf::from(local).join("Android/Sdk/platform-tools/adb.exe"));
    }
    if include_path && let Some(path) = env::var_os("PATH") {
        paths.extend(env::split_paths(&path).map(|dir| dir.join("adb.exe")));
    }
    paths
        .into_iter()
        .find(|file| file.is_absolute() && file.is_file())
}

fn run_adb(adb: &Path, args: &[&str]) -> std::result::Result<String, String> {
    let output = Command::new(adb)
        .args(args)
        .creation_flags(CREATE_NO_WINDOW)
        .output()
        .map_err(|_| "Cannot open Android Platform Tools.".to_owned())?;
    if output.status.success() {
        Ok(String::from_utf8_lossy(&output.stdout).into_owned())
    } else {
        Err(String::from_utf8_lossy(&output.stderr).into_owned())
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Usb {
    Ready,
    Missing,
    Retry,
    Unauthorized,
    Multiple,
    NotInstalled,
    Conflict,
    Error,
}

impl Usb {
    pub fn message(self) -> &'static str {
        match self {
            Self::Ready => "USB ready. Choose Use USB on Android once. Keep the cable connected.",
            Self::Missing => {
                "Get Android Platform Tools. Extract the platform-tools folder next to StickRelay, then retry."
            }
            Self::Retry => {
                "For USB, plug in a data cable and enable USB debugging in Android Developer options."
            }
            Self::Unauthorized => {
                "Unlock Android and approve USB debugging for this computer. Retrying automatically."
            }
            Self::NotInstalled => "Install StickRelay on the connected Android device.",
            Self::Multiple => {
                "Several USB devices found. Leave just the phone you want to use plugged in."
            }
            Self::Conflict => {
                "Another app uses Android port 5555. Disconnect its forwarding before retrying."
            }
            Self::Error => {
                "USB setup failed. Check the cable, debugging permission and Android USB driver."
            }
        }
    }
}

fn mapping(list: &str) -> Option<Usb> {
    for line in list.lines() {
        let mut fields = line.split_whitespace();
        if fields.nth(1) == Some("tcp:5555") {
            return Some(if fields.next() == Some("tcp:5555") {
                Usb::Ready
            } else {
                Usb::Conflict
            });
        }
    }
    None
}

pub fn usb(include_path: bool) -> Usb {
    let Some(adb) = adb_path(include_path) else {
        return Usb::Missing;
    };
    // -d selects only physical USB devices. Never replace another application's mapping.
    match run_adb(&adb, &["-d", "reverse", "--list"]) {
        Ok(list) => {
            if let Some(status) = mapping(&list) {
                return status;
            }
            // Only configure a tablet or phone with a StickRelay installation.
            let installed =
                ["dev.stickrelay.gamepad", "dev.tiltcontroller"]
                    .iter()
                    .any(|package| {
                        run_adb(&adb, &["-d", "shell", "pm", "path", package])
                            .is_ok_and(|output| output.starts_with("package:"))
                    });
            if !installed {
                return Usb::NotInstalled;
            }
            if run_adb(
                &adb,
                &["-d", "reverse", "--no-rebind", "tcp:5555", "tcp:5555"],
            )
            .is_ok()
            {
                Usb::Ready
            } else {
                Usb::Error
            }
        }
        Err(e) if e.contains("unauthorized") => Usb::Unauthorized,
        Err(e) if e.contains("more than one") => Usb::Multiple,
        Err(e) if e.contains("no devices") || e.contains("not found") || e.contains("offline") => {
            Usb::Retry
        }
        Err(_) => Usb::Error,
    }
}

#[test]
fn respects_existing_usb_mappings() {
    assert_eq!(mapping("UsbFfs tcp:5555 tcp:5555\n"), Some(Usb::Ready));
    assert_eq!(mapping("UsbFfs tcp:5555 tcp:8800\n"), Some(Usb::Conflict));
    assert_eq!(mapping("UsbFfs tcp:5556 tcp:5555\n"), None);
}
