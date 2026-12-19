#[path = "process.rs"]
mod process;
#[path = "setup.rs"]
mod setup;
use setup::{Usb, Wifi};
use std::sync::mpsc::{self, Receiver};
use std::time::{Duration, Instant};
use windows_sys::Win32::UI::Shell::ShellExecuteW;

use std::io;
use std::net::{Ipv4Addr, UdpSocket};
use std::os::windows::process::CommandExt;
use std::process::Command;
use std::ptr::{null, null_mut};

use windows_sys::Win32::Foundation::{HWND, LPARAM, LRESULT, RECT, WPARAM};
use windows_sys::Win32::Graphics::Gdi::{
    COLOR_WINDOW, COLOR_WINDOWTEXT, CreateFontW, DeleteObject, FW_NORMAL, FW_SEMIBOLD, GetSysColor,
    GetSysColorBrush, HDC, HFONT, SetBkColor, SetTextColor,
};
use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
use windows_sys::Win32::System::Threading::CREATE_NO_WINDOW;
use windows_sys::Win32::UI::Controls::EM_SETSEL;
use windows_sys::Win32::UI::HiDpi::{
    AdjustWindowRectExForDpi, DPI_AWARENESS_CONTEXT_SYSTEM_AWARE, GetDpiForSystem,
    SetProcessDpiAwarenessContext,
};
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{EnableWindow, SetFocus};
use windows_sys::Win32::UI::WindowsAndMessaging::*;

use process::{ReceiverProcess, Update};

const START: usize = 101;
const COPY: usize = 102;
const TEST: usize = 103;
const ADDRESS: usize = 104;
const WIFI: usize = 105;
const USB: usize = 106;
const CHECK: usize = 107;
const ACTION: u32 = WM_APP + 1;
const CLOSE: u32 = WM_APP + 2;

struct Font(HFONT);

impl Font {
    fn new(height: i32, weight: u32) -> Self {
        // Keep the font alive until the window and its controls are destroyed.
        Self(unsafe {
            CreateFontW(
                -height,
                0,
                0,
                0,
                weight as i32,
                0,
                0,
                0,
                1,
                0,
                0,
                0,
                0,
                w!("Segoe UI"),
            )
        })
    }
}

impl Drop for Font {
    fn drop(&mut self) {
        if !self.0.is_null() {
            unsafe { DeleteObject(self.0) };
        }
    }
}

use windows_sys::core::w;

pub fn run() -> io::Result<()> {
    unsafe { SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_SYSTEM_AWARE) };
    let dpi = unsafe { GetDpiForSystem() }.max(96);
    let scale = |value: i32| (value * dpi as i32 + 48) / 96;
    let body = Font::new(scale(15), FW_NORMAL);
    let title = Font::new(scale(26), FW_SEMIBOLD);
    let window = create_window(scale(494), scale(476), dpi)?;
    let mut app = match Desktop::create(window, scale, &body, &title) {
        Ok(app) => app,
        Err(error) => {
            unsafe { DestroyWindow(window) };
            return Err(error);
        }
    };
    if unsafe { SetTimer(window, 1, 100, None) } == 0 {
        unsafe { DestroyWindow(window) };
        return Err(io::Error::last_os_error());
    }
    unsafe {
        ShowWindow(window, SW_SHOWNORMAL);
        SetFocus(app.toggle);
    }

    let mut message = MSG::default();
    loop {
        match unsafe { GetMessageW(&mut message, null_mut(), 0, 0) } {
            -1 => return Err(io::Error::last_os_error()),
            0 => return Ok(()),
            _ => {}
        }
        if message.hwnd == window {
            match message.message {
                ACTION => {
                    app.action(message.wParam);
                    continue;
                }
                CLOSE => {
                    app.closing = true;
                    app.stop();
                    if app.receiver.is_none() {
                        unsafe { DestroyWindow(window) };
                    }
                    continue;
                }
                WM_TIMER => {
                    app.tick();
                    if app.closing && app.receiver.is_none() {
                        unsafe { DestroyWindow(window) };
                    }
                    continue;
                }
                _ => {}
            }
        }
        unsafe {
            if IsDialogMessageW(window, &message) == 0 {
                TranslateMessage(&message);
                DispatchMessageW(&message);
            }
        }
    }
}

pub fn show_error(error: &str) {
    let message = wide(error);
    unsafe { MessageBoxW(null_mut(), message.as_ptr(), w!("StickRelay"), MB_ICONERROR) };
}

fn create_window(width: i32, height: i32, dpi: u32) -> io::Result<HWND> {
    // SAFETY: the class, callback, and module handle remain valid throughout the message loop.
    unsafe {
        let module = GetModuleHandleW(null());
        let class = WNDCLASSW {
            lpfnWndProc: Some(window_proc),
            hInstance: module,
            hIcon: LoadIconW(null_mut(), IDI_APPLICATION),
            hCursor: LoadCursorW(null_mut(), IDC_ARROW),
            hbrBackground: GetSysColorBrush(COLOR_WINDOW),
            lpszClassName: w!("StickRelayDesktop"),
            ..WNDCLASSW::default()
        };
        if RegisterClassW(&class) == 0 {
            return Err(io::Error::last_os_error());
        }
        let style = WS_CAPTION | WS_SYSMENU | WS_MINIMIZEBOX;
        let mut rect = RECT {
            left: 0,
            top: 0,
            right: width,
            bottom: height,
        };
        if AdjustWindowRectExForDpi(&mut rect, style, 0, WS_EX_CONTROLPARENT, dpi) == 0 {
            return Err(io::Error::last_os_error());
        }
        let window = CreateWindowExW(
            WS_EX_CONTROLPARENT,
            class.lpszClassName,
            w!("StickRelay"),
            style,
            CW_USEDEFAULT,
            CW_USEDEFAULT,
            rect.right - rect.left,
            rect.bottom - rect.top,
            null_mut(),
            null_mut(),
            module,
            null(),
        );
        if window.is_null() {
            Err(io::Error::last_os_error())
        } else {
            Ok(window)
        }
    }
}

unsafe extern "system" fn window_proc(
    window: HWND,
    message: u32,
    wparam: WPARAM,
    lparam: LPARAM,
) -> LRESULT {
    // The window procedure posts actions so UI changes happen outside reentrant Win32 callbacks.
    unsafe {
        match message {
            WM_COMMAND if matches!(wparam, START | COPY | TEST | WIFI | USB | CHECK) => {
                PostMessageW(window, ACTION, wparam, 0);
                0
            }
            WM_CLOSE => {
                PostMessageW(window, CLOSE, 0, 0);
                0
            }
            WM_DESTROY => {
                KillTimer(window, 1);
                PostQuitMessage(0);
                0
            }
            WM_CTLCOLORSTATIC => {
                let dc = wparam as HDC;
                SetBkColor(dc, GetSysColor(COLOR_WINDOW));
                SetTextColor(dc, GetSysColor(COLOR_WINDOWTEXT));
                GetSysColorBrush(COLOR_WINDOW) as LRESULT
            }
            _ => DefWindowProcW(window, message, wparam, lparam),
        }
    }
}

struct Desktop {
    window: HWND,
    wifi: HWND,
    usb: HWND,
    wifi_note: HWND,
    usb_note: HWND,
    pin: HWND,
    wifi_state: Wifi,
    usb_state: Option<Usb>,
    wifi_check: Option<Receiver<Wifi>>,
    usb_check: Option<Receiver<Usb>>,
    wifi_due: Instant,
    usb_due: Instant,
    usb_enabled: bool,
    status: HWND,
    detail: HWND,
    address: HWND,
    copy: HWND,
    toggle: HWND,
    test: HWND,
    receiver: Option<ReceiverProcess>,
    error: Option<String>,
    stopping: bool,
    closing: bool,
}

impl Desktop {
    fn create(
        window: HWND,
        scale: impl Fn(i32) -> i32,
        body: &Font,
        title: &Font,
    ) -> io::Result<Self> {
        let control = |class: *const u16,
                       caption: *const u16,
                       style: WINDOW_STYLE,
                       id: usize,
                       [x, y, width, height]: [i32; 4],
                       font: &Font| {
            // The window owns the child controls. All geometry and text are supplied on this thread.
            let hwnd = unsafe {
                CreateWindowExW(
                    0,
                    class,
                    caption,
                    WS_CHILD | WS_VISIBLE | style,
                    scale(x),
                    scale(y),
                    scale(width),
                    scale(height),
                    window,
                    id as HMENU,
                    GetModuleHandleW(null()),
                    null(),
                )
            };
            if hwnd.is_null() {
                return Err(io::Error::last_os_error());
            }
            unsafe { SendMessageW(hwnd, WM_SETFONT, font.0 as usize, 1) };
            Ok(hwnd)
        };
        let status = control(
            w!("STATIC"),
            w!("Receiver stopped"),
            0,
            0,
            [24, 18, 446, 36],
            title,
        )?;
        let detail = control(w!("STATIC"), w!(""), 0, 0, [24, 58, 446, 55], body)?;
        control(
            w!("STATIC"),
            w!("PC address"),
            0,
            0,
            [24, 122, 270, 20],
            body,
        )?;
        control(
            w!("STATIC"),
            w!("Wi-Fi PIN"),
            0,
            0,
            [348, 122, 118, 20],
            body,
        )?;
        let address = control(
            w!("EDIT"),
            w!(""),
            WS_BORDER | WS_TABSTOP | ES_READONLY as u32,
            ADDRESS,
            [24, 150, 181, 28],
            body,
        )?;
        let copy = control(
            w!("BUTTON"),
            w!("Copy address"),
            WS_TABSTOP,
            COPY,
            [214, 149, 110, 30],
            body,
        )?;
        let toggle = control(
            w!("BUTTON"),
            w!("Start receiver"),
            WS_TABSTOP | BS_DEFPUSHBUTTON as u32,
            START,
            [24, 417, 148, 34],
            body,
        )?;
        let test = control(
            w!("BUTTON"),
            w!("Game Controllers"),
            WS_TABSTOP,
            TEST,
            [182, 417, 150, 34],
            body,
        )?;
        let pin = control(w!("STATIC"), w!("—"), 0, 0, [348, 144, 122, 38], title)?;
        let wifi = control(
            w!("BUTTON"),
            w!("Check Wi-Fi"),
            WS_TABSTOP,
            WIFI,
            [24, 206, 136, 36],
            body,
        )?;
        let wifi_note = control(
            w!("STATIC"),
            w!("Checking Windows network settings…"),
            0,
            0,
            [177, 201, 293, 88],
            body,
        )?;
        let usb = control(
            w!("BUTTON"),
            w!("Set up USB"),
            WS_TABSTOP,
            USB,
            [24, 309, 136, 36],
            body,
        )?;
        let usb_note = control(w!("STATIC"), w!(""), 0, 0, [177, 304, 293, 96], body)?;
        control(
            w!("BUTTON"),
            w!("Refresh"),
            WS_TABSTOP,
            CHECK,
            [342, 417, 128, 34],
            body,
        )?;
        let mut app = Self {
            window,
            pin,
            wifi,
            usb,
            wifi_note,
            usb_note,
            wifi_state: Wifi::Unknown,
            usb_state: None,
            wifi_check: None,
            usb_check: None,
            wifi_due: Instant::now(),
            usb_due: Instant::now(),
            usb_enabled: false,
            status,
            detail,
            address,
            copy,
            toggle,
            test,
            receiver: None,
            error: None,
            stopping: false,
            closing: false,
        };
        app.refresh_address();
        app.show_stopped();
        Ok(app)
    }

    fn action(&mut self, action: usize) {
        if self.closing {
            return;
        }
        match action {
            START if self.receiver.is_some() => self.stop(),
            START => self.start(),
            COPY => unsafe {
                SendMessageW(self.address, EM_SETSEL, 0, -1);
                SendMessageW(self.address, WM_COPY, 0, 0);
                SendMessageW(self.address, EM_SETSEL, 0, 0);
            },
            CHECK => {
                self.refresh_address();
                self.wifi_due = Instant::now();
                self.usb_due = Instant::now();
            }
            WIFI => self.wifi_action(),
            USB => {
                if self.usb_state == Some(Usb::Missing) && setup::adb_path().is_none() {
                    self.open("https://developer.android.com/tools/releases/platform-tools");
                } else {
                    self.usb_enabled = true;
                    self.usb_due = Instant::now();
                    set_text(self.usb_note, "Checking USB cable and phone authorization…");
                }
            }
            TEST => {
                let explorer = std::env::var_os("SystemRoot")
                    .map(std::path::PathBuf::from)
                    .map(|path| path.join("System32").join("control.exe"));
                let program = explorer.unwrap_or_else(|| "control.exe".into());
                if let Err(error) = Command::new(program)
                    .arg("joy.cpl")
                    .creation_flags(CREATE_NO_WINDOW)
                    .spawn()
                {
                    show_error(&format!("Could not open Game Controllers. {error}"));
                }
            }
            _ => {}
        }
    }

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

    fn wifi_action(&mut self) {
        match self.wifi_state {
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
        self.wifi_due = Instant::now() + Duration::from_secs(2);
    }

    fn setup_tick(&mut self) {
        let now = Instant::now();
        if let Some(check) = &self.wifi_check {
            match check.try_recv() {
                Err(mpsc::TryRecvError::Empty) => {}
                result => {
                    let status = result.unwrap_or(Wifi::Unknown);
                    self.wifi_state = status;
                    self.wifi_check = None;
                    self.wifi_due = now + Duration::from_secs(20);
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
            }
        } else if now >= self.wifi_due {
            let (tx, rx) = mpsc::channel();
            self.wifi_check = Some(rx);
            std::thread::spawn(move || {
                let _ = tx.send(setup::check_wifi());
            });
        }
        if !self.usb_enabled || self.stopping {
            return;
        }
        if let Some(check) = &self.usb_check {
            match check.try_recv() {
                Err(mpsc::TryRecvError::Empty) => {}
                result => {
                    let status = result.unwrap_or(Usb::Error);
                    self.usb_state = Some(status);
                    self.usb_check = None;
                    self.usb_due =
                        now + Duration::from_secs(if status == Usb::Ready { 5 } else { 2 });
                    self.usb_enabled = !matches!(status, Usb::Error | Usb::Conflict | Usb::Missing);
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
        } else if now >= self.usb_due {
            let (tx, rx) = mpsc::channel();
            self.usb_check = Some(rx);
            std::thread::spawn(move || {
                let _ = tx.send(setup::usb());
            });
        }
    }

    fn refresh_address(&self) {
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

    fn start(&mut self) {
        self.error = None;
        self.refresh_address();
        match ReceiverProcess::start() {
            Ok(receiver) => {
                self.receiver = Some(receiver);
                set_text(self.status, "Starting receiver…");
                set_text(self.detail, "Creating the virtual Xbox 360 controller.");
                set_text(self.toggle, "Stop receiver");
            }
            Err(error) => {
                self.error = Some(error.to_string());
                self.show_stopped();
            }
        }
    }

    fn stop(&mut self) {
        if let Some(receiver) = self.receiver.as_mut() {
            receiver.stop();
            self.stopping = true;
            set_text(self.status, "Stopping receiver…");
            set_text(self.detail, "Releasing the virtual controller.");
            enable(self.toggle, false);
            enable(self.test, false);
        }
    }

    fn tick(&mut self) {
        if !self.closing {
            self.setup_tick();
        }
        let Some(receiver) = self.receiver.as_mut() else {
            return;
        };
        let finished = receiver.finished();
        let updates: Vec<_> = receiver.updates.try_iter().collect();
        for update in updates {
            match update {
                Update::Error(error) => self.error = Some(error),
                _ if self.stopping => {}
                Update::Ready { pin, usb } => {
                    set_text(self.pin, &pin);
                    enable(self.usb, usb);
                    if !usb {
                        set_text(
                            self.usb_note,
                            "TCP 5555 is busy. Close the other listener and restart the receiver.",
                        );
                    } else {
                        set_text(
                            self.usb_note,
                            "Connect a data cable and choose Set up USB. Approve USB debugging only on a trusted PC.",
                        );
                    }
                    self.show_waiting();
                    enable(self.test, true);
                }
                Update::Status {
                    watchdog,
                    peer,
                    hz,
                    drops,
                } => match watchdog.as_str() {
                    "armed" => {
                        set_text(self.status, "Controller connected");
                        let client = if peer == "127.0.0.1" || peer == "::1" {
                            "USB or local sender"
                        } else {
                            &peer
                        };
                        set_text(
                            self.detail,
                            &format!("{client}\n{hz} updates/s  •  {drops} stale packets"),
                        );
                    }
                    "neutral" => {
                        set_text(self.status, "Waiting for input");
                        set_text(
                            self.detail,
                            "The controller is at rest. Reopen the Android app to resume.",
                        );
                    }
                    _ => self.show_waiting(),
                },
            }
        }
        match finished {
            Ok(None) => {}
            Ok(Some(success)) => {
                if !success && !self.stopping && self.error.is_none() {
                    self.error =
                        Some("The receiver exited unexpectedly. Try starting it again.".into());
                }
                self.receiver = None;
                self.show_stopped();
            }
            Err(error) => {
                self.error = Some(error.to_string());
                self.receiver = None;
                self.show_stopped();
            }
        }
    }

    fn show_waiting(&self) {
        set_text(self.status, "Waiting for Android");
        set_text(
            self.detail,
            "Open PC on Android. Choose Wi-Fi and enter the PIN below, or set up USB with a data cable.",
        );
    }

    fn show_stopped(&mut self) {
        self.stopping = false;
        self.usb_enabled = false;
        self.usb_check = None;
        self.usb_state = None;
        set_text(self.pin, "—");
        set_text(self.usb, "Set up USB");
        set_text(
            self.usb_note,
            "Start the receiver to set up USB. Android requires USB debugging and a data cable.",
        );
        enable(self.usb, false);
        if let Some(error) = &self.error {
            set_text(self.status, "Receiver error");
            set_text(self.detail, error);
        } else {
            set_text(self.status, "Receiver stopped");
            set_text(
                self.detail,
                "Start the receiver to connect your Android controller.",
            );
        }
        set_text(self.toggle, "Start receiver");
        enable(self.toggle, true);
        enable(self.test, false);
    }
}

fn set_text(hwnd: HWND, value: &str) {
    let text = wide(value);
    unsafe { SetWindowTextW(hwnd, text.as_ptr()) };
}

fn wide(value: &str) -> Vec<u16> {
    value.encode_utf16().chain([0]).collect()
}

fn enable(hwnd: HWND, enabled: bool) {
    unsafe { EnableWindow(hwnd, enabled.into()) };
}
