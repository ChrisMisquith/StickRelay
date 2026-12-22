#[path = "connections.rs"]
mod connections;
#[path = "process.rs"]
mod process;
#[path = "setup.rs"]
mod setup;
use connections::Connections;
use windows_sys::core::w;

use std::io;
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

const SETUP: usize = 110;
const DEVICES: usize = 108;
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

pub fn run() -> io::Result<()> {
    use windows::Win32::System::WinRT::{RO_INIT_SINGLETHREADED, RoInitialize, RoUninitialize};
    // NetworkInformation caches its factory across background checks. Keep WinRT
    // alive between them, even when no worker thread is running.
    unsafe { RoInitialize(RO_INIT_SINGLETHREADED) }.map_err(io::Error::other)?;
    let result = run_window();
    unsafe { RoUninitialize() };
    result
}

fn run_window() -> io::Result<()> {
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
        SetFocus(app.devices);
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

fn confirm(window: HWND, title: &str, message: &str) -> bool {
    unsafe {
        MessageBoxW(
            window,
            wide(message).as_ptr(),
            wide(title).as_ptr(),
            MB_YESNO | MB_DEFBUTTON2 | MB_ICONQUESTION,
        ) == IDYES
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
            WM_COMMAND
                if matches!(
                    wparam,
                    START | COPY | TEST | WIFI | USB | CHECK | DEVICES | SETUP
                ) =>
            {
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
    setup_button: HWND,
    setup_items: [HWND; 8],
    setup_height: i32,
    expanded: bool,
    connected: bool,
    window: HWND,
    wifi: HWND,
    usb: HWND,
    wifi_note: HWND,
    android_ip: HWND,
    usb_note: HWND,
    devices: HWND,
    code: String,
    ids: Vec<String>,
    connections: Connections,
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
        let label = |text, bounds| control(w!("STATIC"), text, 0, 0, bounds, body);
        let button = |id, text, bounds| {
            let style = if id == START {
                BS_DEFPUSHBUTTON as u32
            } else {
                0
            };
            control(w!("BUTTON"), text, WS_TABSTOP | style, id, bounds, body)
        };

        let status = control(
            w!("STATIC"),
            w!("Receiver stopped"),
            0,
            0,
            [24, 18, 312, 36],
            title,
        )?;
        let detail = label(w!(""), [24, 58, 446, 55])?;
        let setup_button = button(SETUP, w!("Hide setup"), [340, 18, 130, 34])?;
        let caption = label(w!("PC address"), [24, 180, 270, 20])?;
        let address = control(
            w!("EDIT"),
            w!(""),
            WS_BORDER | WS_TABSTOP | ES_READONLY as u32,
            ADDRESS,
            [24, 207, 181, 30],
            body,
        )?;
        let copy = button(COPY, w!("Copy address"), [214, 207, 115, 30])?;
        let toggle = button(START, w!("Start receiver"), [24, 120, 148, 34])?;
        let test = button(TEST, w!("Game Controllers"), [182, 120, 150, 34])?;
        let devices = button(DEVICES, w!("Controllers"), [340, 120, 130, 34])?;
        let wifi = button(WIFI, w!("Check Wi-Fi"), [24, 260, 136, 36])?;
        let android_ip = control(
            w!("EDIT"),
            w!(""),
            WS_BORDER | WS_TABSTOP,
            109,
            [24, 303, 136, 28],
            body,
        )?;
        unsafe {
            ShowWindow(android_ip, SW_HIDE);
        }
        let wifi_note = label(
            w!("Checking Windows network settings…"),
            [177, 258, 293, 88],
        )?;
        let usb = button(USB, w!("Check USB"), [24, 365, 136, 36])?;
        let usb_note = label(w!(""), [177, 363, 293, 96])?;
        let refresh = button(CHECK, w!("Refresh"), [340, 207, 130, 30])?;
        let mut app = Self {
            setup_button,
            setup_items: [
                caption, address, copy, refresh, wifi, wifi_note, usb, usb_note,
            ],
            setup_height: scale(298),
            expanded: true,
            connected: false,
            window,
            devices,
            code: String::new(),
            ids: Vec::new(),
            wifi,
            usb,
            wifi_note,
            android_ip,
            usb_note,
            connections: Connections::new(),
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
        app.show_stopped();
        app.start();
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
            DEVICES => self.manage_trust(),
            SETUP => self.show_setup(!self.expanded),
            CHECK => self.refresh_connections(),
            WIFI => self.wifi_action(),
            USB => self.usb_action(),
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

    fn show_setup(&mut self, expanded: bool) {
        if self.expanded == expanded {
            return;
        }
        self.expanded = expanded;
        set_text(
            self.setup_button,
            if expanded { "Hide setup" } else { "Show setup" },
        );
        // Hidden fields must also leave the keyboard tab order.
        unsafe {
            for item in self.setup_items {
                ShowWindow(item, if expanded { SW_SHOW } else { SW_HIDE });
            }
            let mut rect = RECT::default();
            GetWindowRect(self.window, &mut rect);
            let delta = if expanded {
                self.setup_height
            } else {
                -self.setup_height
            };
            SetWindowPos(
                self.window,
                null_mut(),
                0,
                0,
                rect.right - rect.left,
                rect.bottom - rect.top + delta,
                SWP_NOMOVE | SWP_NOZORDER | SWP_NOACTIVATE,
            );
        }
        self.show_android_ip();
    }

    fn set_connected(&mut self, connected: bool) {
        if self.connected != connected {
            self.connected = connected;
            self.show_setup(!connected);
        }
    }

    fn manage_trust(&mut self) {
        let Some(receiver) = &mut self.receiver else {
            return;
        };
        let question =
            |message: &str| confirm(self.window, "StickRelay • Wi-Fi controllers", message);
        if !self.code.is_empty() {
            if question(&format!(
                "Does Android show {}?\n\nOnly trust this device if both codes match.",
                self.code
            )) {
                receiver.command(&format!("ALLOW {}", self.code));
            } else {
                receiver.command(&format!("DENY {}", self.code));
            }
            return;
        }
        if self.ids.is_empty() {
            unsafe {
                MessageBoxW(
                    self.window,
                    w!("No trusted controllers. Choose PC → Pair via Wi-Fi on Android."),
                    w!("StickRelay"),
                    MB_OK,
                );
            }
            return;
        }
        unsafe {
            let menu = CreatePopupMenu();
            if menu.is_null() {
                return;
            }
            for (i, id) in self.ids.iter().enumerate() {
                AppendMenuW(
                    menu,
                    MF_STRING,
                    i + 1,
                    wide(&format!("Forget {id}")).as_ptr(),
                );
            }
            let mut rect = RECT::default();
            GetWindowRect(self.devices, &mut rect);
            let choice = TrackPopupMenu(
                menu,
                TPM_RETURNCMD,
                rect.left,
                rect.bottom,
                0,
                self.window,
                null(),
            );
            DestroyMenu(menu);
            if choice > 0
                && let Some(id) = self.ids.get(choice as usize - 1)
                && question(&format!("Disconnect and forget controller {id}?"))
            {
                receiver.command(&format!("FORGET {id}"));
            }
        }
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
        while let Some(update) = self
            .receiver
            .as_ref()
            .and_then(|r| r.updates.try_recv().ok())
        {
            self.handle_update(update);
        }
        match finished {
            Ok(None) => return,
            Ok(Some(false)) if !self.stopping && self.error.is_none() => {
                self.error =
                    Some("The receiver exited unexpectedly. Try starting it again.".into());
            }
            Err(error) => self.error = Some(error.to_string()),
            _ => {}
        }
        self.receiver = None;
        self.show_stopped();
    }

    fn handle_update(&mut self, update: Update) {
        match update {
            Update::Error(error) => self.error = Some(error),
            _ if self.stopping => {}
            Update::Trust { code, ids } => {
                self.code = code;
                self.ids = ids;
                let text = if self.code.is_empty() {
                    format!("Controllers ({})", self.ids.len())
                } else {
                    "Review pair".into()
                };
                set_text(self.devices, &text);
            }
            Update::Ready { usb } => {
                enable(self.devices, true);
                enable(self.usb, usb);
                if !usb {
                    set_text(
                        self.usb_note,
                        "TCP 5555 is busy. Close the other listener and restart the receiver.",
                    );
                } else {
                    self.start_usb(false);
                }
                self.show_waiting();
                enable(self.test, true);
            }
            Update::Status {
                watchdog,
                peer,
                hz,
                drops,
            } => {
                self.set_connected(watchdog == "armed");
                match watchdog.as_str() {
                    "armed" => {
                        let local = matches!(peer.as_str(), "127.0.0.1" | "::1");
                        set_text(
                            self.status,
                            if local {
                                "USB connected"
                            } else {
                                "Wi-Fi connected"
                            },
                        );
                        set_text(
                            self.detail,
                            &format!("{hz} updates/s  •  {drops} stale packets"),
                        );
                    }
                    "neutral" => {
                        set_text(self.status, "Waiting for input");
                        set_text(
                            self.detail,
                            "Open StickRelay on Android to resume, or choose PC to reconnect.",
                        );
                    }
                    _ => self.show_waiting(),
                }
            }
        }
    }

    fn show_waiting(&self) {
        set_text(self.status, "Waiting for Android");
        set_text(
            self.detail,
            "Open PC on Android. Choose this PC for Wi-Fi or plug in a data cable and tap Use USB.",
        );
    }

    fn show_stopped(&mut self) {
        self.set_connected(false);
        self.stopping = false;
        self.connections.stop_usb();
        enable(self.devices, false);
        set_text(self.devices, "Controllers");
        set_text(self.usb, "Check USB");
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
