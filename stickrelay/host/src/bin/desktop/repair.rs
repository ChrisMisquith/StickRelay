use super::wide;
use std::net::Ipv4Addr;
use std::os::windows::io::{AsRawHandle, FromRawHandle, OwnedHandle};
use std::path::Path;
use windows_sys::Win32::Foundation::HWND;
use windows_sys::Win32::Security::Cryptography::*;
use windows_sys::Win32::System::Threading::GetExitCodeProcess;
use windows_sys::Win32::UI::Shell::{SEE_MASK_NOCLOSEPROCESS, SHELLEXECUTEINFOW, ShellExecuteExW};
use windows_sys::Win32::UI::WindowsAndMessaging::SW_HIDE;
use windows_sys::core::w;

pub struct Repair(OwnedHandle);

impl Repair {
    pub fn start(
        window: HWND,
        system: &str,
        host: &Path,
        ips: Option<(Ipv4Addr, Ipv4Addr)>,
    ) -> Option<Self> {
        let exe = wide(&format!(r"{system}\WindowsPowerShell\v1.0\powershell.exe"));
        let script = command(host.to_str()?, ips);
        let args = encoded_args(&script)?;
        let mut info = SHELLEXECUTEINFOW {
            cbSize: size_of::<SHELLEXECUTEINFOW>() as u32,
            fMask: SEE_MASK_NOCLOSEPROCESS,
            hwnd: window,
            lpVerb: w!("runas"),
            lpFile: exe.as_ptr(),
            lpParameters: args.as_ptr(),
            nShow: SW_HIDE,
            ..Default::default()
        };
        // The process handle is owned by the GUI. Never wait on the window thread.
        unsafe {
            if ShellExecuteExW(&mut info) == 0 || info.hProcess.is_null() {
                return None;
            }
            Some(Self(OwnedHandle::from_raw_handle(info.hProcess)))
        }
    }

    pub fn result(&self) -> Option<u32> {
        let mut code = 0;
        if unsafe { GetExitCodeProcess(self.0.as_raw_handle(), &mut code) } == 0 {
            return Some(1);
        }
        (code != 259).then_some(code) // STILL_ACTIVE
    }
}

// Pass path characters as integers, never as PowerShell syntax. The only other
// inputs are parsed IPv4 addresses. No writable script file is elevated.
fn command(host: &str, ips: Option<(Ipv4Addr, Ipv4Addr)>) -> String {
    let path = host
        .encode_utf16()
        .map(|c| c.to_string())
        .collect::<Vec<_>>()
        .join(",");
    let params = match ips {
        Some((pc, phone)) => format!("'{pc}' '{phone}' $false"),
        None => "'' '' $true".into(),
    };
    format!(
        "& {{\n{}\n}} (-join [char[]]({path})) {params}",
        include_str!("repair.ps1")
    )
}

// Windows PowerShell's EncodedCommand takes base64 UTF-16LE, preserving newlines.
fn encoded_args(script: &str) -> Option<Vec<u16>> {
    let input: Vec<_> = script.encode_utf16().collect();
    let mut args: Vec<_> = "-NoProfile -NonInteractive -EncodedCommand "
        .encode_utf16()
        .collect();
    let offset = args.len();
    args.resize(32700, 0);
    let mut available = (args.len() - offset) as u32;
    let ok = unsafe {
        CryptBinaryToStringW(
            input.as_ptr().cast(),
            (input.len() * 2) as u32,
            CRYPT_STRING_BASE64 | CRYPT_STRING_NOCRLF,
            args[offset..].as_mut_ptr(),
            &mut available,
        )
    };
    (ok != 0).then_some(args)
}

#[test]
fn repair_arguments_are_data_only() {
    let path = r"C:\Chris's $(unexpected)\tilt-controller-host.exe";
    let add = command(path, Some(([10, 0, 0, 1].into(), [10, 0, 0, 2].into())));
    assert!(!add.contains("unexpected"));
    assert!(add.ends_with("'10.0.0.1' '10.0.0.2' $false"));
    assert!(encoded_args(&add).is_some());
    assert!(command(path, None).ends_with("'' '' $true"));
}

#[test]
fn firewall_ranges_exclude_only_the_phone_and_keep_ipv6_blocked() {
    // Run just the pure range calculation, without administrator rights or firewall calls.
    let script = include_str!("repair.ps1");
    let function = script
        .split_once("function OtherAddresses")
        .unwrap()
        .1
        .split_once("$rules =")
        .unwrap()
        .0;
    let result = std::process::Command::new("powershell.exe")
        .args(["-NoProfile", "-NonInteractive", "-Command"])
        .arg(format!(
            "function OtherAddresses{function}\nOtherAddresses '192.168.1.255'"
        ))
        .output()
        .unwrap();
    assert!(result.status.success());
    assert_eq!(
        String::from_utf8_lossy(&result.stdout)
            .lines()
            .collect::<Vec<_>>(),
        [
            "0.0.0.0-192.168.1.254",
            "192.168.2.0-255.255.255.255",
            "::/1",
            "8000::/1"
        ]
    );
}
