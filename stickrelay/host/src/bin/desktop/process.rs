use std::io::{self, BufRead, BufReader, Write};
use std::os::windows::process::CommandExt;
use std::process::{Child, ChildStdin, Command, Stdio};
use std::sync::mpsc::{self, Receiver};
use std::thread;
use std::time::{Duration, Instant};

use windows_sys::Win32::System::Threading::CREATE_NO_WINDOW;

pub enum Update {
    Ready {
        usb: bool,
    },
    Trust {
        code: String,
        ids: Vec<String>,
    },
    Status {
        watchdog: String,
        peer: String,
        hz: String,
        drops: String,
    },
    Error(String),
}

pub struct ReceiverProcess {
    child: Child,
    control: Option<ChildStdin>,
    reader: Option<thread::JoinHandle<()>>,
    stop_at: Option<Instant>,
    pub updates: Receiver<Update>,
}

impl ReceiverProcess {
    pub fn start() -> io::Result<Self> {
        let path = std::env::current_exe()?.with_file_name("tilt-controller-host.exe");
        if !path.is_file() {
            return Err(io::Error::new(
                io::ErrorKind::NotFound,
                "Keep stickrelay.exe and tilt-controller-host.exe in the same folder.",
            ));
        }
        let mut child = Command::new(path)
            .arg("--gui-child")
            .creation_flags(CREATE_NO_WINDOW)
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()?;
        let control = child.stdin.take();
        let output = child.stdout.take().expect("the receiver's output is piped");
        let (publish, updates) = mpsc::channel();
        let reader = thread::Builder::new()
            .name("receiver-status".into())
            .spawn(move || {
                for line in BufReader::new(output).lines() {
                    let Ok(line) = line else { break };
                    if let Some(update) = parse(&line)
                        && publish.send(update).is_err()
                    {
                        break;
                    }
                }
            });
        let reader = match reader {
            Ok(reader) => reader,
            Err(error) => {
                drop(control);
                let _ = child.wait();
                return Err(error);
            }
        };
        Ok(Self {
            child,
            control,
            reader: Some(reader),
            stop_at: None,
            updates,
        })
    }

    pub fn command(&mut self, command: &str) {
        if let Some(control) = &mut self.control {
            let _ = writeln!(control, "{command}");
        }
    }

    pub fn stop(&mut self) {
        if self.stop_at.is_none() {
            self.stop_at = Some(Instant::now());
            // Closing the pipe asks the receiver to neutralize and unplug the virtual pad.
            self.control.take();
        }
    }

    pub fn finished(&mut self) -> io::Result<Option<bool>> {
        if let Some(status) = self.child.try_wait()? {
            if let Some(reader) = self.reader.take() {
                let _ = reader.join();
            }
            return Ok(Some(status.success()));
        }
        if self
            .stop_at
            .is_some_and(|at| at.elapsed() >= Duration::from_secs(8))
        {
            self.child.kill()?;
        }
        Ok(None)
    }
}

fn parse(line: &str) -> Option<Update> {
    if let Some(info) = line.strip_prefix("TRUST\t") {
        let (code, ids) = info.split_once('\t')?;
        return Some(Update::Trust {
            code: code.into(),
            ids: ids
                .split(',')
                .filter(|s| !s.is_empty())
                .map(String::from)
                .collect(),
        });
    }
    if let Some(usb) = line.strip_prefix("READY\t") {
        return Some(Update::Ready {
            usb: usb.parse().ok()?,
        });
    }
    if let Some(error) = line.strip_prefix("ERROR\t") {
        return Some(Update::Error(error.to_owned()));
    }
    let mut fields = line.strip_prefix("STATUS\t")?.split('\t');
    Some(Update::Status {
        watchdog: fields.next()?.into(),
        peer: fields.next()?.into(),
        hz: fields.next()?.into(),
        drops: fields.next()?.into(),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn receiver_messages_preserve_usb_state_and_empty_peers() {
        assert!(matches!(
            parse("READY\ttrue"),
            Some(Update::Ready { usb: true })
        ));
        assert!(
            matches!(parse("STATUS\twaiting\t\t0\t3"), Some(Update::Status {peer,hz,drops,..}) if peer.is_empty() && hz=="0" && drops=="3")
        );
        assert!(parse("STATUS\tarmed").is_none());
        assert!(parse("READY\t123456").is_none());
    }
}
