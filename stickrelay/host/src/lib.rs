#[cfg(any(windows, test))]
pub mod pairing;
pub mod protocol;
#[cfg(any(windows, test))]
mod trust;

#[cfg(any(windows, test))]
pub mod receiver;
