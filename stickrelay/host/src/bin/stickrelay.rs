#![cfg_attr(all(windows, not(test)), windows_subsystem = "windows")]

#[cfg(windows)]
#[path = "desktop/window.rs"]
mod window;

#[cfg(windows)]
fn main() {
    if let Err(error) = window::run() {
        window::show_error(&error.to_string());
    }
}

#[cfg(not(windows))]
fn main() {
    eprintln!("StickRelay requires Windows.");
    std::process::exit(1);
}
