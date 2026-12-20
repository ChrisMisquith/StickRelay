# StickRelay releases

Run the following in PowerShell from the `stickrelay` project directory. Bump Android's version code and version name and the installer version before each new release.

## License and source

For releases after 0.7.1, include the [GPLv3 license](../../LICENSE) and identify StickRelay as `GPL-3.0-only`. Provide the complete corresponding source alongside the downloads, including the build and installation scripts and any required dependency sources. Link to the exact source version from the release page and retain the applicable third-party notices. The Windows installer already copies the root license.

## Android

Install JDK 25, Android SDK Platform 37 and Build Tools 36.0.0. Set `JAVA_HOME` and `ANDROID_HOME`.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
.\tools\Sign-Android.ps1
```

Only publish `app/build/outputs/apk/release/StickRelay.apk`. Check the package is `dev.stickrelay.gamepad`, the manifest is non-debuggable and the signing certificate matches the previous release. The debug application ID remains `dev.tiltcontroller` for earlier test installs. Its data is separate.

**Official release certificate SHA-256**

```text
99e8b1008f8e766c7800821d7386060ca4caa00d1814f7762af9153542116b01
```

The certificate fingerprint stays constant across updates. The APK checksum changes for each build. Anyone with Android Build Tools can check a downloaded APK with `apksigner verify --verbose --print-certs <file.apk>`.

### Signing identity

Only for a new, independent signing identity, run `.\tools\Sign-Android.ps1 -CreateKey` once. It creates a PKCS12 keystore outside Git and protects its password with Windows DPAPI. An independent fork should use its own package ID and publish its own fingerprint.

Keep a separate encrypted backup on secure offline storage. From the original Windows account, use a new destination path and set a strong backup password when keytool asks. Save that password separately.

```powershell
.\tools\Sign-Android.ps1 -BackupTo 'E:\StickRelay-backup.p12'
& "$env:JAVA_HOME\bin\keytool.exe" -list -v -keystore 'E:\StickRelay-backup.p12' -alias stickrelay
```

Check the backup fingerprint. A DPAPI password file alone cannot restore the key on another machine. To recover, use the backup directly with `apksigner sign --ks <backup.p12> --ks-key-alias stickrelay --out <signed.apk> <unsigned.apk>` and enter the backup password interactively. Never commit keystores, passwords or backup files.

## Windows

Build using Rust MSVC x64 and Inno Setup 6.7 or newer. Use a clean checkout with the repository root license present. For public builds, remap local paths in Rust diagnostics.

```powershell
Push-Location host
$env:RUSTFLAGS = "--remap-path-prefix=$HOME=~"
cargo test --locked
cargo build --release --locked --bins
ISCC.exe installer\StickRelay.iss
Pop-Location
```

The installer is under `host/target/installer/`. For portable use, package `stickrelay.exe` and `tilt-controller-host.exe` from `host/target/release/` together. The installer offers a checksum-verified download of the official ViGEmBus installer if the service or driver file is missing. Silent installation skips the driver. Do not change the pinned hash without verifying the upstream publisher and release. The app uninstaller leaves shared drivers alone.

The Windows builds currently lack a trusted Authenticode signature. Publish SHA-256 checksums for every asset. Test first install, reinstall, virtual controller input, disconnect timeout and uninstall. Keep older GitHub release assets intact.
