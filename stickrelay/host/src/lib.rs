#[cfg(any(windows, test))]
mod pairing;
pub mod protocol;

#[cfg(any(windows, test))]
pub mod receiver;
