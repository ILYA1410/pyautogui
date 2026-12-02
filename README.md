# PyAutoGUI Clicker

PyAutoGUI Clicker is a standalone mouse auto-clicker for Windows and a touch auto-clicker for Android. Both apps include a graphical interface, configurable click bursts, a start delay, repeat limits, and keyboard controls. The apps run locally and store their settings on the device. Neither app depends on the Python PyAutoGUI package.

## Downloads

Get the latest binaries from [GitHub Releases](https://github.com/ilya1410/pyautogui/releases/latest). Each release includes a SHA-256 checksum file.

| File | Requirements |
| --- | --- |
| `PyAutoGUI-Windows.exe` | Windows 10 or 11 with .NET Framework 4.6 or later, included with both systems. No Python runtime or installer is required. |
| `PyAutoGUI-Android.apk` | Android 8.0 (API 26) or newer. The app uses a system Accessibility service to send taps. |
| `SHA256SUMS.txt` | SHA-256 checksums for both binaries. |

On Windows, use PowerShell to check a downloaded binary against `SHA256SUMS.txt`.

```powershell
Get-FileHash .\PyAutoGUI-Windows.exe -Algorithm SHA256
Get-FileHash .\PyAutoGUI-Android.apk -Algorithm SHA256
```

## Windows

1. Run `PyAutoGUI-Windows.exe`.
2. Select **Left**, **Right**, or **Middle** as the mouse button.
3. Choose **Follow cursor** to click wherever the pointer is, or choose **Fixed position** to click a screen coordinate. Set X and Y manually, press **F8** at the desired location, or choose **Capture in 3 seconds** and move the pointer into place. Negative coordinates are supported for monitors to the left of or above the primary display.
4. Set the interval, clicks per burst, gap, and limit. With **Follow cursor**, set a start delay so you can move off the app window before the first click.
5. Press **Start** or **F6**. Press **F6**, **F7**, or **Stop** to end the run.

### Windows settings

| Setting | Range or options |
| --- | --- |
| Interval between burst starts | 10–3,600,000 ms |
| Clicks per burst | 1–100 |
| Gap between clicks in a burst | 1–60,000 ms |
| Burst limit | 0–1,000,000. Zero runs continuously. |
| Start delay | 0–60,000 ms |
| Global shortcuts | Choose a function key and an optional shared modifier. Assign a distinct key to each action. |
| Always on top | Keeps the window above normal desktop windows. |

The click counter records mouse clicks successfully submitted to Windows. Settings are saved when a run starts or the window closes, under `%LOCALAPPDATA%\PyAutoGUI\settings.xml`.

The EXE is unsigned, so Windows may show a publisher warning. Windows can block synthetic input to elevated applications when the clicker runs with standard privileges. Apps that handle mouse input differently can also ignore synthetic clicks.

## Android

1. Open `PyAutoGUI-Android.apk` on the device. If Android asks for permission to install from that source, follow the system prompt.
2. Open **PyAutoGUI Clicker** and select **Open Accessibility Settings**. Enable **PyAutoGUI Clicker controls** in the list of installed services.
3. Configure a run, then select **Save & Show Floating Controls**. Open the app you want to tap.
4. Select **Pick** and tap the target once. Drag the floating controls by the left handle if the panel covers that position. The selected coordinates are saved for the current screen size and orientation.
5. Select **Start**. Use **Stop** to end the run or **Hide** to stop it and remove the controls. Reopen the main app to show the panel again.

Some Android builds restrict Accessibility settings for sideloaded apps. If Android displays a restricted-setting message, look for **Allow restricted settings** in the app's **App info** menu. Its availability and location depend on the device and Android version.

### Android settings

| Setting | Range or options |
| --- | --- |
| Interval between burst starts | 30–3,600,000 ms |
| Taps per burst | 1–100 |
| Gap between completed taps in a burst | 0–60,000 ms |
| Tap duration | 10–500 ms |
| Burst limit | 0–1,000,000. Zero runs continuously. |
| Start delay | 0–60,000 ms |
| Hardware keyboard shortcuts | Assign a distinct F1–F12 key to each action. Active while the floating panel is visible. |

The Accessibility service dispatches touch gestures and handles the selected hardware shortcuts. It does not request screen-content access or network access and does not record typing. An interrupted gesture stops the current run. Screen-off hides the panel and stops tapping. A display change stops the current run and may require picking a new point. Stop prevents further taps from being scheduled. A tap already submitted to Android can finish.

## Keyboard controls

| Default key | Windows | Android with the floating controls visible |
| --- | --- | --- |
| F6 | Start or stop | Start or stop |
| F7 | Emergency stop | Emergency stop or close the picker |
| F8 | Capture the current cursor position | Open or close the on-screen target picker |

On Windows, a status message lists shortcuts that the system could not register. Choose a different function key or add a modifier. Windows reserves F12 for system debugging. On Android, keyboard handling depends on the device forwarding standard function-key events. The floating controls provide the same core actions on touch-only devices.

## Timing

A burst is a group of clicks or taps. The interval measures the intended time between burst starts. The gap applies between consecutive clicks or taps inside one burst. The engine completes the current burst before starting the next one, even if the burst takes longer than the configured interval.

For example, 3 clicks per burst with a 500 ms interval and an 80 ms gap produces groups of three clicks roughly twice per second. With a burst limit of 10, the run ends after 30 clicks. Timer resolution, device load, touch duration, and application behavior affect the actual rate.

## Build from source

The Windows app uses C# and WinForms. The Android app uses Java and the Android SDK. The PowerShell build script requires no package restore or Gradle download.

```powershell
.\build.ps1 -Platform Windows
```

For Android, install JDK 17 or newer, Android SDK Platform 36, and Android SDK Build Tools 35.0.0 or newer. Set `JAVA_HOME` and `ANDROID_HOME`, or pass `-JavaHome` and `-AndroidSdk` explicitly. Compile SDK 36 is a build requirement. The APK supports Android 8.0 and newer.

```powershell
.\build.ps1 -Platform Android -CreateLocalSigningKey
```

The first local Android build creates a signing key and password in the ignored `keystores/` directory. Keep both files private and back them up. Future updates to an installed copy need the same signing key. An APK signed with a newly generated key cannot update the GitHub release in place.

To use an existing signing key, set `PYAUTOGUI_KEYSTORE_PASSWORD` in your build environment, then pass its file and alias.

```powershell
.\build.ps1 -Platform Android -Keystore 'C:\private\clicker.p12' -KeyAlias 'pyautogui'
```

With the prerequisites installed, omit `-Platform` to build both apps at once. The output goes to `out/`. The build script checks APK alignment and validates its signature.

## Source layout

| Path | Contents |
| --- | --- |
| `windows/` | WinForms interface, global shortcuts, native mouse input engine, and Windows manifest. |
| `android/` | Settings screen, floating controls, Accessibility service, and Android resources. |
| `build.ps1` | Builds the EXE and APK and prints their SHA-256 checksums. |
