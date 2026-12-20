<div align="center">
  <img src="./stickrelay/assets/banner.jpg" width="100%" alt="StickRelay — a phone with illuminated gamepad controls" />
  <h1><img src="./stickrelay/assets/icon.png" width="40" alt="" align="absmiddle" /> StickRelay</h1>
  <p>Turn your Android phone or tablet into a customizable Xbox 360 gamepad for Windows over Wi-Fi or USB.</p>
  <p>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 8.0+" />
    <img src="https://img.shields.io/badge/Windows-x64-0078D4" alt="Windows x64 build" />
    <img src="https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose" />
    <img src="https://img.shields.io/badge/Rust-1.88%2B-D18B66?logo=rust&logoColor=white" alt="Rust 1.88+" />
    <a href="./LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0--only-167C65" alt="GPL-3.0-only" /></a>
  </p>
  <p>
    <a href="https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.7.1/StickRelay-0.7.1.apk"><img src="https://img.shields.io/badge/Download-Android_APK-167C65?style=for-the-badge&logo=android&logoColor=white" alt="Download Android APK" /></a>
    <a href="https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.7.1/StickRelay-0.7.1-windows-x64-setup.exe"><img src="https://img.shields.io/badge/Download-Windows_x64_Setup-315BB3?style=for-the-badge" alt="Download Windows x64 installer" /></a>
  </p>
  <p><a href="https://github.com/ChrisMisquith/StickRelay/releases/tag/stickrelay-v0.7.1">0.7.1 release &amp; checksums</a> · <a href="#quick-start">Quick start</a> · <a href="#build-from-source">Build from source</a></p>
</div>

## Demo & screenshots

<table>
  <tr>
    <td width="50%" align="center"><a href="./stickrelay/assets/controller-ui.png"><img src="./stickrelay/assets/controller-ui.png" width="400" alt="Nothing Phone (2) gamepad showing 61 percent right trigger pressure" /></a><br /><strong>Analog throttle</strong> · RT at 61%</td>
    <td width="50%" align="center"><a href="./stickrelay/assets/driving.png"><img src="./stickrelay/assets/driving.png" width="400" alt="Driving preset in the phone editor with steering buttons, brake and pedals" /></a><br /><strong>Driving preset</strong> · layout preview</td>
  </tr>
  <tr>
    <td align="center"><a href="./stickrelay/assets/tablet-editor.png"><img src="./stickrelay/assets/tablet-editor.png" width="400" alt="Galaxy Tab S9 with the Add controls palette open beside the layout grid" /></a><br /><strong>Galaxy Tab S9</strong> · control palette</td>
    <td align="center"><a href="./stickrelay/assets/receiver.png"><img src="./stickrelay/assets/receiver.png" width="246" alt="Windows receiver with its local address masked and the Start receiver button visible" /></a><br /><strong>Windows</strong> · receiver setup</td>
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
<summary><strong>Feature gallery · resizing, triggers, tilt and vibration</strong></summary>

<table>
  <tr>
    <td width="50%" align="center"><a href="./stickrelay/assets/resize-handles.png"><img src="./stickrelay/assets/resize-handles.png" width="400" alt="Selected RT with eight resize handles on a Galaxy Tab S9" /></a><br /><strong>Drag a corner or edge</strong></td>
    <td width="50%" align="center"><a href="./stickrelay/assets/resize.png"><img src="./stickrelay/assets/resize.png" width="400" alt="Independent width and height sliders set to 160 and 153 percent with the ratio locked" /></a><br /><strong>Fine-tune size or lock the ratio</strong></td>
  </tr>
  <tr>
    <td align="center"><a href="./stickrelay/assets/triggers.png"><img src="./stickrelay/assets/triggers.png" width="400" alt="RT deadzone, full-output threshold and highlight switch" /></a><br /><strong>Choose when RT reaches 100%</strong></td>
    <td align="center"><a href="./stickrelay/assets/tilt.png"><img src="./stickrelay/assets/tilt.png" width="400" alt="Tilt deadzone and steering angle with tap to recenter enabled" /></a><br /><strong>Set the steering angle</strong></td>
  </tr>
  <tr>
    <td align="center" colspan="2"><a href="./stickrelay/assets/vibration.png"><img src="./stickrelay/assets/vibration.png" width="400" alt="Separate switches for LT, RT, tilt and game rumble with a pulse length slider" /></a><br /><strong>Choose which actions vibrate</strong></td>
  </tr>
</table>

</details>

## Key features

- **Tune each input.** Set independent deadzones and full-output thresholds for both sticks and triggers. By default, the top 15% of trigger travel gives full pressure.
- **Steer by tilt.** Calibrate at a comfortable angle and route steering to either stick. Touch that stick to take manual control until you release it.
- **Save a layout per game.** Drag controls from the palette, switch between analog and digital triggers, and resize controls from 40% to 260% where space allows.
- **Recover from a dropped connection.** The receiver rejects stale snapshots and releases every input after 200 ms without fresh state.
- **Feel game feedback.** Forward Xbox rumble to the Android vibrator, with separate switches for game rumble, full LT, full RT and tilt calibration.

## How it works

```mermaid
flowchart TD
    A["Android touch and orientation sensors"] --> B["Kotlin controller state"]
    B --> C["16-byte input snapshot"]
    C -->|"Wi-Fi · UDP 5555"| R["Rust receiver"]
    C -->|"USB · framed TCP via adb reverse"| U["Windows loopback bridge"]
    U -->|"Local UDP"| R
    R --> V["Validate sender, packet and sequence"]
    V --> W["ViGEmBus virtual Xbox 360 controller"]
    W -->|"XInput"| G["Windows game"]
    G -.->|"Motor request"| W
    W -.->|"Rumble notification"| R
    R -.->|"4-byte feedback over the active link"| H["Android vibration"]
```

Android targets **200 snapshots per second** during streaming. That is a 5 ms send interval. End-to-end input latency also depends on the network, Windows and the game.

## Quick start

1. **Windows 10/11 x64** — Run [StickRelay Setup](https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.7.1/StickRelay-0.7.1-windows-x64-setup.exe). It installs both programs for your Windows account and creates a Start menu shortcut. If the virtual controller driver is missing, leave **ViGEmBus** selected. Setup verifies the download and opens the driver's own wizard, which needs administrator approval. Open **StickRelay → Start receiver**.
2. **Android 8.0+** — Install the [release-signed APK](https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.7.1/StickRelay-0.7.1.apk) and open **PC** in the gamepad toolbar. This installs separately from the older debug builds. If you have both, the release app is the one with version **0.7.1** in Android's App info.
3. **Connect** — Choose one route below, then tap **Connect → Play**. One Android device controls the gamepad at a time.
4. **Verify** — On Windows, select **Game Controllers → Xbox 360 Controller → Properties → Test**. Move a stick and press A. **Stop receiver** removes the virtual controller.

| Route | Windows | Android |
| --- | --- | --- |
| **Wi-Fi** | Join the same trusted network. Check the displayed address and six-digit PIN. Choose **Allow Wi-Fi** if offered on a trusted Private network. | Select **Wi-Fi**, pick the matching PC or enter its IPv4 address, then enter the current PIN. |
| **USB** | Connect a data cable and click **Set up USB**. If prompted, extract [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) beside the app so it can find `platform-tools/adb.exe`. | Enable **Developer options → USB debugging**, authorize your own PC and select **USB** once Windows reports it ready. |

> [!IMPORTANT]
> The Windows installer and app are unsigned. Windows may warn about an unknown publisher. Compare your download with the [release checksums](https://github.com/ChrisMisquith/StickRelay/releases/tag/stickrelay-v0.7.1) before running it. The Wi-Fi PIN helps prevent accidental connections. The PIN and input packets travel unencrypted, so use a trusted LAN. Only authorize USB debugging on a trusted PC.

<details>
<summary><strong>Upgrades, portable Windows ZIP and uninstall</strong></summary>

- **Android** — The release ID is `dev.stickrelay.gamepad`. The older debug ID is `dev.tiltcontroller`. Layouts and presets are separate. Recreate any settings you want to keep before uninstalling the debug app. Future releases use the same release ID and signing key.
- **Portable Windows** — Download the [ZIP](https://github.com/ChrisMisquith/StickRelay/releases/download/stickrelay-v0.7.1/StickRelay-0.7.1-windows-x64.zip), extract both executables together and open `stickrelay.exe`. You can keep an existing 0.7.0 receiver. Close it before launching a second copy.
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

Open **Edit layout → Add controls → More** for **Xbox default** and **Driving layout**. Move the dock if it covers a control. Use **Size** for separate width and height sliders or select **Lock ratio**. The editor checks for overlaps.

| Control | Default response |
| --- | --- |
| Analog LT / RT | Neutral through 5% travel, full at 85%. Digital triggers are on/off. |
| LS / RS | 8% radial deadzone, full at the edge. |
| Tilt | 2° deadzone, full at 35°. Tap to calibrate or recenter, hold to turn off. Requires an orientation sensor. |

**Control settings → Apply** updates the draft. Choose **Done** to save the layout and tuning together, or **Cancel** to discard the draft. Vibration strength depends on hardware support. The Share control has no dedicated Xbox 360 button bit.

</details>

<details>
<summary><strong>Architecture and protocol</strong></summary>

- [Android input](./stickrelay/app/src/main/java/dev/tiltcontroller/ControllerState.kt) resolves manual stick input and tilt. The [sender](./stickrelay/app/src/main/java/dev/tiltcontroller/transport/GamepadTransport.kt) keeps the latest analog state and queues discrete changes to preserve short taps between periodic updates.
- [Kotlin](./stickrelay/app/src/main/java/dev/tiltcontroller/protocol/GamepadWire.kt) and [Rust](./stickrelay/host/src/protocol.rs) share a little-endian binary format. Each input snapshot contains type and version, a wrapping 16-bit sequence number, a button mask, four signed stick axes and two trigger bytes.
- The [USB bridge](./stickrelay/host/src/wired.rs) reads length-prefixed TCP messages and relays them locally to the same [receiver](./stickrelay/host/src/receiver.rs) used for Wi-Fi. Pings and stale input cannot reset the watchdog.
- The [Win32 app](./stickrelay/host/src/bin/stickrelay.rs) starts the receiver as a child process. The standalone receiver defaults to loopback and runs without GUI PIN pairing.

</details>

<details>
<summary><strong>Troubleshooting and a PC-only demo</strong></summary>

- **No PC listed?** Try **Find PC** or enter the address manually. Guest networks can isolate devices. A receiver restart generates a new PIN.
- **Firewall blocked?** Use **Check Wi-Fi**. The optional rule covers the receiver executable on private networks, local subnet, UDP 5555. Moving the executable can require a new rule. Review explicit blocks in Windows Firewall.
- **USB unavailable?** Check the data cable, debugging prompt and Platform Tools. Connect one USB device. Disable USB debugging when finished.
- **No gamepad?** Check ViGEmBus and both Windows executables. Open `joy.cpl` to check input independently of the game.

To test without a phone, build the Windows binaries, start the receiver in the GUI, disconnect Android and run this in a second PowerShell window from the repository root.

```powershell
.\stickrelay\host\target\release\test-sender.exe --port 5555 --seconds 10
```

Watch the stick sweeps, trigger ramps and button presses. The controller should return to rest after the sender stops.

</details>

## License

Copyright © 2026 Chris Misquith. StickRelay is licensed under the [GNU General Public License, version 3 only](./LICENSE) (`GPL-3.0-only`).

[License for the v0.7.1 downloads](https://github.com/ChrisMisquith/StickRelay/blob/stickrelay-v0.7.1/LICENSE)
