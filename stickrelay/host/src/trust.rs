use std::{fs, io, path::PathBuf};
use windows_sys::Win32::Foundation::LocalFree;
use windows_sys::Win32::Security::Cryptography::{
    CRYPT_INTEGER_BLOB, CRYPTPROTECT_UI_FORBIDDEN, CryptProtectData, CryptUnprotectData,
};

pub type Key = [u8; 32];

pub struct Trust {
    path: PathBuf,
    pub secret: Key,
    pub controllers: Vec<Key>,
}

// DPAPI binds both the private key and integrity of the allowlist to this Windows user.
fn protect(data: &mut [u8], encrypt: bool) -> io::Result<Vec<u8>> {
    use std::ptr::{null, null_mut};
    let input = CRYPT_INTEGER_BLOB {
        cbData: data.len() as u32,
        pbData: data.as_mut_ptr(),
    };
    let mut output = CRYPT_INTEGER_BLOB::default();
    // SAFETY: input lives through the call. DPAPI owns the output until LocalFree.
    unsafe {
        let ok = if encrypt {
            CryptProtectData(
                &input,
                null(),
                null(),
                null(),
                null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut output,
            )
        } else {
            CryptUnprotectData(
                &input,
                null_mut(),
                null(),
                null(),
                null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut output,
            )
        };
        if ok == 0 {
            return Err(io::Error::last_os_error());
        }
        let bytes = std::slice::from_raw_parts(output.pbData, output.cbData as usize).to_vec();
        LocalFree(output.pbData.cast());
        Ok(bytes)
    }
}

impl Trust {
    pub fn load() -> io::Result<Self> {
        let dir = PathBuf::from(
            std::env::var_os("LOCALAPPDATA")
                .ok_or_else(|| io::Error::other("Missing local app data"))?,
        )
        .join("StickRelay");
        fs::create_dir_all(&dir)?;
        Self::open(dir.join("controllers.v1"))
    }

    pub(crate) fn open(path: PathBuf) -> io::Result<Self> {
        if !path.try_exists()? {
            let pair = crate::pairing::builder()
                .generate_keypair()
                .map_err(io::Error::other)?;
            let trust = Self {
                path,
                secret: pair.private.try_into().unwrap(),
                controllers: vec![],
            };
            trust.save()?;
            return Ok(trust);
        }
        let data = protect(&mut fs::read(&path)?, false)?;
        if data.len() < 32 || data.len() % 32 != 0 {
            return Err(io::Error::other("Invalid pairing store"));
        }
        Ok(Self {
            path,
            secret: data[..32].try_into().unwrap(),
            controllers: data[32..].as_chunks::<32>().0.to_vec(),
        })
    }

    pub fn save(&self) -> io::Result<()> {
        let mut data = self.secret.to_vec();
        for key in &self.controllers {
            data.extend(key);
        }
        let temp = self.path.with_extension("tmp");
        fs::write(&temp, protect(&mut data, true)?)?;
        fs::rename(temp, &self.path)
    }
}
