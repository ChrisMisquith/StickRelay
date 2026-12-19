#[cfg(windows)]
mod windows;
#[cfg(windows)]
mod wired;

#[cfg(windows)]
fn main() -> Result<(), Box<dyn std::error::Error>> {
    windows::run()
}

#[cfg(not(windows))]
fn main() {
    eprintln!("The virtual gamepad receiver requires Windows and ViGEmBus.");
    std::process::exit(1);
}
