# StickRelay

StickRelay is a native Android gamepad with a customizable fullscreen layout. Its Windows receiver presents Android input to games as a virtual Xbox 360 controller.

## Controls

- The default layout includes A/B/X/Y, a D-pad, both sticks and stick clicks, LB/RB, analog LT/RT, View, Menu, Guide, and Share.
- Analog triggers respond across their full width and show the current pressure. LT and RT can each switch to a digital hold button.
- **Edit layout** opens a canvas for adding, moving, removing, and resizing controls. Drag the corner or edge handles on a selected control to stretch its width and height (like an image), or tap **Size** for exact Width/Height sliders, a **Lock ratio** toggle, and a **Reset** button. The **Add controls** menu shows scaled control previews and adapts to phone and tablet screen sizes. The toolbar can dock at either edge. **Done** saves the layout on the device.
- Select a control and open **Size** for a 40–260% slider and 5% adjustments. Larger sizes depend on the space around the control. Button labels follow the control size. The D-pad keeps diagonal input in its smaller touch area.
- **Add controls → More** includes a compact tilt steering toggle and a driving preset. Tap **Tilt** to turn tilt steering on and set the center angle (long-press to recalibrate, tap again to turn off). Tilt drives the Left Stick (or Right Stick, configurable in **Edit layout**) without conflicting with manual thumbstick input: touching the stick temporarily takes manual control until released.

## Connect to Windows

Install ViGEmBus 1.22.0. Double-click `host/target/debug/stickrelay.exe` and choose **Start receiver**. Keep `tilt-controller-host.exe` in the same folder. The window shows the PC address, connection status, and input rate. **Game Controllers** opens the Windows panel for checking input, and **Stop receiver** removes the virtual controller. [ViGEmBus installer](https://github.com/nefarius/ViGEmBus/releases/tag/v1.22.0)

To build the two executables from source, install the Rust MSVC toolchain and run these commands once from the project root.

```powershell
Set-Location host
cargo build --locked
```

On the same trusted Wi-Fi network, open **PC** next to **Edit layout**, choose **Wi-Fi**, and tap **Find PC**. Select the laptop or enter the **PC address** shown in the Windows window. Tap **Connect**, wait for the receiver to respond, then tap **Close** and play. On densely packed layouts, open **PC connection** from the editor.

If neither discovery nor a manual address works, check whether Windows Firewall allows inbound UDP to the receiver on the selected port for the **Private** network and local subnet. A matching explicit block rule takes precedence over an allow rule.

For a USB cable, start the receiver in the Windows window. With Android USB debugging enabled, run the forwarding command from the PC.

```powershell
adb reverse tcp:5555 tcp:5555
```

Choose **USB** in the app and connect on port **5555**. With multiple ADB devices connected, select the one on the cable using `adb -d reverse tcp:5555 tcp:5555`. In Game Controllers, open the Xbox 360 controller's **Properties → Test** to see inputs move. The receiver accepts one active controller at a time.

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
