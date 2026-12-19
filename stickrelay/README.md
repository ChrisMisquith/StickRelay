# StickRelay

StickRelay is a native Android gamepad with a customizable fullscreen layout. Its Windows receiver presents Android input to games as a virtual Xbox 360 controller.

## Controls

- The default layout includes A/B/X/Y, a D-pad, both sticks and stick clicks, LB/RB, analog LT/RT, View, Menu, Guide, and Share.
- Analog triggers respond across their full width and show the current pressure. LT and RT can each switch to a digital hold button.
- **Edit layout** opens a canvas for adding, moving, removing, and resizing controls. Drag the corner or edge handles on a selected control to stretch its width and height (like an image), or tap **Size** for exact Width/Height sliders, a **Lock ratio** toggle, and a **Reset** button. The **Add controls** menu shows scaled control previews and adapts to phone and tablet screen sizes. The toolbar can dock at either edge. **Done** saves the layout on the device.
- Select a control and open **Size** for a 40–260% slider and 5% adjustments. Larger sizes depend on the space around the control. Button labels follow the control size. The D-pad keeps diagonal input in its smaller touch area.
- **Add controls → More** includes tilt steering and the driving preset. A manual stick takes priority over tilt until released.

## Control settings

Open **Edit layout → Control settings**. Selecting a trigger or stick in the editor first opens its tab. **Apply** updates the draft. Tap **Done** in the editor to save, or **Cancel** to discard the draft. Use **Reset this response** to reset one control, or **Reset all control settings** for the original defaults.

- **LT and RT** respond independently. By default the bottom 5% is neutral, the middle 80% scales smoothly, and the top 15% gives full pressure. Set the deadzone to 0% and full output to 100% for the original travel. Full-pressure highlighting is optional. Digital triggers are unaffected.
- **LS and RS** each have a radial deadzone and a full-output threshold. The defaults are 8% and 100% of stick travel. Lower the threshold to reach maximum output sooner.
- **Tilt** defaults to a 2° deadzone and full steering at 35°. Lower the full-steering angle for faster turns. Tap Tilt to start at your current angle. Tap again to recenter or hold to turn off. Disable tap-to-recenter for the previous tap-to-toggle and hold-to-recenter behavior.
- **Vibration** has separate switches for full LT, full RT, tilt calibration and PC rumble. Turn off all four for silent controller feedback. Trigger pulses rearm below 95% output. Local pulses have adjustable duration and, where supported, strength. Active game rumble takes priority.

## Connect to Windows

Install ViGEmBus 1.22.0. Double-click `host/target/debug/stickrelay.exe` and choose **Start receiver**. Keep `tilt-controller-host.exe` in the same folder. The window shows the PC address, connection status, and input rate. **Game Controllers** opens the Windows panel for checking input, and **Stop receiver** removes the virtual controller. [ViGEmBus installer](https://github.com/nefarius/ViGEmBus/releases/tag/v1.22.0)

To build the two executables from source, install the Rust MSVC toolchain and run these commands once from the project root.

```powershell
Set-Location host
cargo build --locked
```

### Wi-Fi

1. Connect both devices to the same trusted network. In Windows, click **Refresh** to check the network. Only mark a network Private if you trust it.
2. If offered, choose **Allow Wi-Fi** and approve the administrator prompt. This permits the receiver executable on UDP 5555 from the local subnet on Private networks. Explicit block rules require review in Windows Firewall.
3. On Android, open **PC → Wi-Fi**. Discovery runs automatically. Check that the address matches the Windows window, or select it from the results. Enter the six-digit PIN from Windows and tap **Connect → Play**. On crowded layouts open **PC connection** from the editor.
4. If discovery fails, enter the address manually. Guest networks can isolate devices. Use USB if this happens.

The GUI generates a new PIN each time the receiver starts. It prevents accidental connections. The code and controller packets are unencrypted. Use a trusted network. The standalone CLI receiver is for development and does not enforce pairing.

### USB

1. Connect one Android device using a data cable. If Developer options are hidden, tap **Build number** seven times under **About phone**. Enable **USB debugging** in Developer options. Only authorize a computer you trust.
2. In Windows click **Set up USB**. If ADB is missing, click **Get USB tools**. Extract [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) so the platform-tools folder containing adb.exe sits beside stickrelay.exe. Click the USB button again. Standard Android SDK and PATH installations are also detected.
3. Approve debugging on your unlocked phone. When Windows says **USB ready**, choose **PC → USB → Connect → Play** on Android. USB setup monitors the cable and restores forwarding until the receiver stops. Unplug to clear forwarding and turn off debugging when finished.

Use **Game Controllers → Xbox 360 Controller → Properties → Test** to check input. Only one active controller is supported.


The app saves the selected address, sends input while it is in the foreground, and releases the controls when it leaves play. Enable rumble in the game to receive vibration on a device that supports it.

## Build and run

Open this directory in Android Studio with Android SDK Platform 37 and JDK 25 available. Select an Android device and run the `app` configuration. The minimum supported version is Android 8.0 (API 26).

Build the debug APK and run the local unit tests with the Gradle wrapper:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

On Windows, use `gradlew.bat` with the same tasks. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Implementation

The app uses Kotlin and Jetpack Compose. Input processing and layout geometry are unit-tested separately from the UI. Layouts store normalized positions and sizes in local preferences. Android's orientation sensor is active when tilt steering is part of the saved layout.
