<div align="center">
  <img src="./stickrelay/assets/banner.jpg" width="100%" alt="StickRelay — a phone with illuminated gamepad controls" />
  <h1><img src="./stickrelay/assets/icon.png" width="40" alt="" align="absmiddle" /> StickRelay</h1>
  <p>Turn your Android phone or tablet into a customizable Xbox 360 gamepad for Windows over encrypted Wi-Fi or USB.</p>
  <p>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 8.0+" />
    <img src="https://img.shields.io/badge/Windows-x64-0078D4" alt="Windows x64 build" />
    <img src="https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose" />
    <img src="https://img.shields.io/badge/Rust-1.88%2B-D18B66?logo=rust&logoColor=white" alt="Rust 1.88+" />
    <a href="./LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0--only-167C65" alt="GPL-3.0-only" /></a>
  </p>
  <p>
    <a href="https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.8.2/StickRelay-0.8.2.apk"><img src="https://img.shields.io/badge/Download-Android_APK-167C65?style=for-the-badge&logo=android&logoColor=white" alt="Download Android APK" /></a>
    <a href="https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.8.2/StickRelay-0.8.2-windows-x64-setup.exe"><img src="https://img.shields.io/badge/Download-Windows_x64_Setup-315BB3?style=for-the-badge" alt="Download Windows x64 installer" /></a>
  </p>
  <p><a href="https://github.com/ChrisMisquith/StickRelay/releases/tag/stickrelay-v0.8.2">0.8.2 release &amp; checksums</a> · <a href="#quick-start">Quick start</a> · <a href="#build-from-source">Build from source</a></p>
</div>

> **Upgrading from 0.7.x?** Update both apps for Wi-Fi. Pair once by comparing codes on the two screens. USB still works across versions.

## Demo & screenshots

<table>
  <tr>
    <td width="50%" align="center"><a href="./stickrelay/assets/connect.png"><img src="./stickrelay/assets/connect.png" width="400" alt="Android finds a nearby PC and detects the USB cable" /></a><br /><strong>Choose Wi-Fi or USB</strong></td>
    <td width="50%" align="center"><a href="./stickrelay/assets/usb-connected.png"><img src="./stickrelay/assets/usb-connected.png" width="400" alt="USB connected on the Galaxy Tab S9 with an option to switch to Wi-Fi" /></a><br /><strong>Switch connections without re-pairing</strong></td>
  </tr>
  <tr>
    <td width="50%" align="center"><a href="./stickrelay/assets/driving.png"><img src="./stickrelay/assets/driving.png" width="400" alt="Galaxy Tab S9 running a driving layout with tilt switched off" /></a><br /><strong>360° touch wheel</strong></td>
    <td width="50%" align="center"><a href="./stickrelay/assets/wheel.png"><img src="./stickrelay/assets/wheel.png" width="400" alt="Wheel editor showing 180°, 270° and 360° travel and LS or RS" /></a><br /><strong>Choose travel and steering stick</strong></td>
  </tr>
  <tr>
    <td width="50%" align="center"><a href="./stickrelay/assets/tablet-editor.png"><img src="./stickrelay/assets/tablet-editor.png" width="400" alt="Add controls palette with tilt, wheel, slider and pedals" /></a><br /><strong>Build a layout</strong></td>
    <td width="50%" align="center"><a href="./stickrelay/assets/receiver.png"><img src="./stickrelay/assets/receiver.png" width="400" alt="Windows receiver connected over Wi-Fi at 200 updates per second with setup collapsed" /></a><br /><strong>Compact Windows receiver</strong></td>
  </tr>
</table>

### Game presets

<p align="center">
  <a href="./stickrelay/assets/game-presets.png"><img src="./stickrelay/assets/game-presets.png" width="620" alt="Game presets showing a five-control BeamNG.drive layout and an 18-control Brawlhalla layout" /></a>
</p>

Keep a driving layout for **BeamNG.drive** and a separate gamepad for **Brawlhalla**. These are example names you can create on your device. Switching is manual.

1. Arrange your controls and tune them in **Edit layout**. Choose **Presets → Save as new**, enter a name and tap **Save preset**.
2. Choose **Presets → Load** to preview another setup in the editor. **Done** makes it active. **Cancel** restores the previous active layout.
3. Use **Manage** to rename, update from the editor or delete a preset. These changes save immediately on this device, independently of **Done**.

Each snapshot includes the controls, positions, sizes, tilt target, response settings and vibration preferences. PC connection details stay separate.

<details>
<summary><strong>More screenshots · resizing, triggers, steering and vibration</strong></summary>

<table>
  <tr>
    <td width="50%" align="center"><a href="./stickrelay/assets/resize-handles.png"><img src="./stickrelay/assets/resize-handles.png" width="400" alt="Selected RT with eight resize handles on a Galaxy Tab S9" /></a><br /><strong>Drag a corner or edge</strong></td>
    <td width="50%" align="center"><a href="./stickrelay/assets/resize.png"><img src="./stickrelay/assets/resize.png" width="400" alt="RT width and height sliders in Free mode" /></a><br /><strong>Fine-tune size or lock the ratio</strong></td>
  </tr>
  <tr>
    <td align="center"><a href="./stickrelay/assets/triggers.png"><img src="./stickrelay/assets/triggers.png" width="400" alt="RT deadzone, full-output threshold and highlight switch" /></a><br /><strong>Choose when RT reaches 100%</strong></td>
    <td align="center"><a href="./stickrelay/assets/tilt.png"><img src="./stickrelay/assets/tilt.png" width="400" alt="Tilt deadzone and steering angle with tap to recenter enabled" /></a><br /><strong>Set the steering angle</strong></td>
  </tr>
  <tr>
    <td width="50%" align="center"><a href="./stickrelay/assets/wheel-settings.png"><img src="./stickrelay/assets/wheel-settings.png" width="400" alt="Control settings with 270° travel and LS selected" /></a><br /><strong>Tune the steering wheel</strong></td>
    <td align="center"><a href="./stickrelay/assets/vibration.png"><img src="./stickrelay/assets/vibration.png" width="400" alt="Separate switches for LT, RT, tilt and game rumble with a pulse length slider" /></a><br /><strong>Choose which actions vibrate</strong></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><a href="./stickrelay/assets/controller-ui.png"><img src="./stickrelay/assets/controller-ui.png" width="400" alt="Nothing Phone (2) showing RT at 61%" /></a><br /><strong>Analog throttle on a phone</strong></td>

  </tr>
</table>

</details>

## Key features

- **Connect automatically.** Discover nearby PCs, pair once over Wi-Fi or reconnect a USB cable. Revoke individual controllers from Windows.
- **Steer three ways.** Use tilt, a horizontal slider or a touch wheel with 180°, 270° or 360° travel. Each can steer either stick.
- **Save a layout per game.** Move or resize controls, switch trigger types and save presets. Round controls stay round.
- **Tune input and feedback.** Adjust stick and trigger deadzones, full pressure thresholds and vibration. The default trigger reaches full pressure at 85% travel.
- **Recover from a dropped connection.** The receiver rejects stale snapshots and releases all inputs after 200 ms without a fresh state.

## How it works

```mermaid
flowchart TD
    A["Android touch and orientation sensors"] --> B["Kotlin controller state"]
    B --> C["16-byte input snapshot"]
    C -->|"Paired Wi-Fi"| E["Noise XX session"]
    E -->|"Encrypted UDP · 5555"| R["Rust receiver"]
    C -->|"USB · framed TCP via adb reverse"| U["Windows loopback bridge"]
    U -->|"Local UDP"| R
    R --> V["Validate sender, packet and sequence"]
    V --> W["ViGEmBus virtual Xbox 360 controller"]
    W -->|"XInput"| G["Windows game"]
    G -.->|"Motor request"| W
    W -.->|"Rumble notification"| R
    R -.->|"Rumble over the active link"| H["Android vibration"]
```

Android targets **200 snapshots per second** during streaming. That is a 5 ms send interval. End-to-end input latency also depends on the network, Windows and the game.

## Quick start

1. Close any running receiver. Install [Windows x64 Setup](https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.8.2/StickRelay-0.8.2-windows-x64-setup.exe) on Windows 10 or 11. If ViGEmBus is missing, leave the driver option selected and approve its separate installer. Open **StickRelay**. The receiver starts automatically.
2. Install the [signed Android APK](https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.8.2/StickRelay-0.8.2.apk) on Android 8 or newer. Open **PC** in the toolbar and choose a connection below.
3. Connect using one of the methods below, then tap **Play**. Windows hides the setup controls while connected. Choose **Show setup** to bring them back. To test input on Windows, open **Game Controllers → Xbox 360 Controller → Properties → Test**. One controller can play at a time.

### Wi-Fi

Connect both devices to the same trusted network. Choose **Allow Wi-Fi** on Windows if prompted on a Private network. Open **PC** on Android. Nearby receivers appear automatically. Choose **Pair via Wi-Fi**, or choose the PC by address if several appear. For manual setup, open **Advanced** and enter the PC address shown in Windows.

Click **Review pair** on Windows. Confirm on both screens **only if the codes match**. Android remembers one PC and reconnects when the app opens. **Disconnect** pauses automatic connection until you connect again.

<details>
<summary><strong>Public Wi-Fi, trusted controllers and unpairing</strong></summary>

On trusted Wi-Fi classified as Public, **Allow device** accepts the Android IP shown under **PC → Advanced**. This optional administrator-approved rule applies to the receiver on UDP 5555 and the two local IPv4 addresses. Enter the PC address manually if discovery fails. Use **Remove rule** if the addresses change. Forgetting a controller leaves the firewall rule in place. Networks that isolate clients can still prevent Wi-Fi connections. USB is available offline.

**Fix Wi-Fi** — If Windows blocked the receiver on Public Wi-Fi, enter the Android IP below **Fix Wi-Fi**, click the button and review both addresses before approving Windows' administrator prompt. The receiver checks that both devices are on the same subnet. It excludes the Android address from the receiver’s automatic Public UDP block and adds a wireless allowance limited to those two addresses and UDP 5555. Pairing is still required. **Remove rule** restores the block and removes the allowance. Use it before switching networks or uninstalling. Custom blocks and managed policies require manual review.

In the running Windows receiver, choose **Controllers → Forget** for the ID shown on Android. On Android, use **PC → Advanced → Forget PC** to clear the saved identity. To pair again after revocation, clear the old pairing on both sides.

</details>

### USB

Connect a data cable, enable **Developer options → USB debugging** and authorize only your own PC. On Android, choose **PC → Use USB** once. StickRelay remembers your choice and reconnects when you plug the cable back in. Connecting a cable during Wi-Fi play leaves Wi-Fi active.

Windows looks for [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) in the Android SDK or beside the receiver at `platform-tools/adb.exe`. If your installation is only on PATH, choose **Check USB**. Connect one authorized Android device at a time.

> [!IMPORTANT]
> The Android APK is release-signed. The Windows programs and installer are unsigned and may trigger an unknown publisher warning. Check the [SHA-256 checksums](https://github.com/ChrisMisquith/StickRelay/releases/tag/stickrelay-v0.8.2) before running them.

<details>
<summary><strong>Upgrades, portable Windows ZIP and uninstall</strong></summary>

- **Android** — The release ID is `dev.stickrelay.gamepad`. The older debug ID is `dev.tiltcontroller`. Layouts and presets are separate. Recreate any settings you want to keep before uninstalling the debug app. Future releases use the same release ID and signing key.
- **Portable Windows** — Download the [ZIP](https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.8.2/StickRelay-0.8.2-windows-x64.zip), extract both executables together and open `stickrelay.exe`. Use both executables from the same ZIP.
- **Driver** — Setup checks for the ViGEmBus service and driver file. [ViGEmBus 1.22.0](https://github.com/nefarius/ViGEmBus/releases/tag/v1.22.0) is a separate, archived dependency. If installation was skipped or interrupted, rerun setup or install the driver manually. The optional Wi-Fi firewall rule depends on the receiver path. Use **Check Wi-Fi** again if you moved from the ZIP.
- **Uninstall** — Close StickRelay and remove it from Windows **Settings → Apps**. The shared driver stays installed for other applications.

</details>

## Build from source

Run these PowerShell commands from the **repository root**. Android and Windows build independently.

**Android** · JDK 25 for the Gradle daemon, Android SDK Platform 37 and Platform Tools. Set `ANDROID_HOME` to your SDK and connect one authorized device for installation.

```powershell
Push-Location .\stickrelay
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r .\app\build\outputs\apk\debug\app-debug.apk
& "$env:ANDROID_HOME\platform-tools\adb.exe" shell am start -n dev.tiltcontroller/.MainActivity
Pop-Location
```

**Windows x64** · Rust 1.88+ with the MSVC toolchain and Visual Studio C++ Build Tools. Install ViGEmBus before starting the receiver.

```powershell
Push-Location .\stickrelay\host
cargo test --locked
cargo build --release --locked --bins
.\target\release\stickrelay.exe
Pop-Location
```

For release builds, see [signing and packaging](./stickrelay/tools/RELEASING.md).

<details>
<summary><strong>Control settings and layout presets</strong></summary>

Choose **Edit layout → Add controls → More → Wheel**. Select the wheel in **Edit layout** and choose **180°**, **270°** (default) or **360°** of total travel. The wheel, tilt and steering slider each have a **Steers** selector in the editor and control settings. Choose **LS** (default) or **RS** for each, then tap **Done**. Drag around the rim and release to center. **Tilt** has a separate **ON/OFF** switch.

Open **Edit layout → Add controls → More** for **Xbox default** and **Driving layout**. Move the dock if it covers a control. Under **Size**, sticks, the wheel, the D-pad and A/B/X/Y use one slider to keep their proportions. For other controls, choose **Free** to adjust width and height separately or **Locked** to keep their proportions. The editor checks for overlaps.

| Control | Default response |
| --- | --- |
| Analog LT / RT | Neutral through 5% travel, full at 85%. Digital triggers are on/off. |
| LS / RS | 8% radial deadzone, full at the edge. |
| Tilt | 2° deadzone, full at 35°. Tap to calibrate or recenter. Use the adjacent switch to toggle tilt. Requires an orientation sensor. |

**Control settings → Apply** updates the draft. Choose **Done** to save the layout and tuning together, or **Cancel** to discard the draft. Vibration strength depends on hardware support. The Share control has no dedicated Xbox 360 button bit.

</details>

<details>
<summary><strong>Architecture and protocol</strong></summary>

- [Android input](./stickrelay/app/src/main/java/dev/tiltcontroller/ControllerState.kt) resolves manual stick input and tilt. The [sender](./stickrelay/app/src/main/java/dev/tiltcontroller/transport/GamepadTransport.kt) keeps the latest analog state and queues discrete changes to preserve short taps between periodic updates.
- [Kotlin](./stickrelay/app/src/main/java/dev/tiltcontroller/protocol/GamepadWire.kt) and [Rust](./stickrelay/host/src/protocol.rs) share a little-endian binary format. Each input snapshot contains type and version, a wrapping 16-bit sequence number, a button mask, four signed stick axes and two trigger bytes.
- The [USB bridge](./stickrelay/host/src/wired.rs) reads length-prefixed TCP messages and relays them locally to the same [receiver](./stickrelay/host/src/receiver.rs) used for Wi-Fi. Pings and stale input cannot reset the watchdog.
- The GUI Wi-Fi link uses Noise XX with X25519, ChaChaPoly and SHA-256. Windows protects the trusted key list with DPAPI. Android wraps its keys with Android Keystore. Discovery remains visible on the LAN. Only use the standalone command-line receiver on loopback or a trusted network.
- The [Win32 app](./stickrelay/host/src/bin/stickrelay.rs) starts the receiver as a child process. The standalone receiver defaults to loopback and runs without GUI pairing.

</details>

<details>
<summary><strong>Troubleshooting and a PC-only demo</strong></summary>

- **No PC listed?** Leave **PC** open while the receiver starts. If discovery fails, use **Advanced** to enter the PC address and port. Guest networks can isolate devices. Make sure both devices are running 0.8.2.
- **Firewall blocked?** Use **Check Wi-Fi**. The Private rule covers the local subnet on UDP 5555. The Public Wi-Fi rule is limited to a pair of local addresses. Moving the executable can require a new rule. Review explicit blocks in Windows Firewall.
- **USB unavailable?** Check the data cable, debugging prompt and Platform Tools. Connect one USB device. Disable USB debugging when finished.
- **No gamepad?** Check ViGEmBus and both Windows executables. Open `joy.cpl` to check input independently of the game.

To test without a phone, build the Windows binaries, start the receiver in the GUI, disconnect Android and run this in a second PowerShell window from the repository root.

```powershell
.\stickrelay\host\target\release\test-sender.exe --port 5555 --seconds 10
```

Watch the stick sweeps, trigger ramps and button presses. The controller should return to rest after the sender stops.

</details>

## License

Copyright © 2026 Chris Misquith. The current StickRelay source is licensed under the [GNU General Public License, version 3 only](./LICENSE) (`GPL-3.0-only`).
