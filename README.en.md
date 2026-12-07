<p align="center"><img src="docs/images/app-icon.png" width="128" alt="Time Control FS"></p>

# Time Control FS

**Android system time control without root access.**

Version: **1.0.0**  
Android: **11 and later (API 30+)**

[Русская версия](README.md)

## About

Time Control FS is designed to quickly advance Android system time by a specified interval without opening system settings.

The application is optimized for split-screen use alongside Fallout Shelter. It can also be used with other games and applications that require quick system time adjustments.

Privileged operations are performed through Shizuku. Root access is not required.

## Key Features

- Advance system time with one-minute precision.
- Select an interval from 1 minute to 24 hours and 59 minutes.
- Apply the selected interval repeatedly.
- Display the current system time and date.
- Track the cumulative time offset.
- Control automatic time detection.
- Quickly restore the current time.
- Preserve the selected interval and cumulative offset between application launches.
- Support Android split-screen mode.
- Monitor the Shizuku connection status.
- Access diagnostic logs.

## Screenshots

### Main Screen

The application interface provides all essential time controls within a single window.

<img src="docs/images/main-screen.webp" width="280" alt="Main screen">

### Split-Screen Mode

Running Time Control FS alongside Fallout Shelter allows users to control system time without repeatedly switching between applications.

<img src="docs/images/split-screen.webp" width="900" alt="Split-screen mode with Fallout Shelter">

## System Requirements

| Parameter | Requirement |
|---|---|
| Operating system | Android 11 or later |
| Minimum API level | 30 |
| Shizuku | Installed and running |
| Root access | Not required |
| Split-screen mode | Supported by the device and the other application |

Version 1.0.0 has been tested on a OnePlus 15 running Android 17.

## Download

The release is available from [GitHub Releases](https://github.com/metilenlc/TimeControlFS/releases) as a ZIP archive containing the signed APK and license documents.

## Installation

1. Install [Shizuku](https://shizuku.rikka.app/).
2. Start the Shizuku service by following the instructions for your device.
3. Download the Time Control FS ZIP archive from GitHub Releases and extract the APK before installation.
4. Install the application, allowing installation from the selected source if necessary.
5. Launch Time Control FS.
6. Grant the application Shizuku permission.
7. Make sure the connection status displays “Shizuku: OK”.

Android wireless debugging can be used to start Shizuku without root access.

Shizuku may need to be restarted after rebooting the device.

## Usage

### Selecting a Time Interval

Three controls are used to select the time interval:

| Control | Purpose | Range |
|---|---|---|
| H | Hours | 0–24 |
| 10m | Tens of minutes | 0–50 |
| M | Minutes | 0–9 |

Values can be adjusted by tapping the arrow buttons, pressing and holding them, or swiping vertically.

### Advancing System Time

1. Select the desired time interval.
2. Tap the button displaying the selected interval, for example, +01:12.
3. The application disables automatic time detection and advances system time by the selected interval.
4. Once the operation succeeds, the cumulative time offset is updated.

The selected interval is preserved, allowing it to be applied repeatedly without additional adjustments.

### Cumulative Time Offset

The cumulative time offset represents the sum of successfully completed time advancement operations.

It does not represent a measurement of the actual difference between system time and real time.

Enabling automatic time detection does not reset this value.

### Automatic Time

The automatic time switch controls Android's automatic system time detection.

When enabled, Android can restore the correct time. Synchronization speed depends on the device and the availability of a time source.

The selected interval and cumulative offset are preserved.

### Reset Time

The reset time button:

- Enables automatic time detection.
- Clears the cumulative offset after confirming that automatic time detection has been enabled.
- Resets all interval controls to zero.

### Split-Screen Mode

1. Launch Time Control FS and the other application.
2. Activate Android's native split-screen mode.
3. Position Time Control FS alongside the other application.
4. Adjust the window sizes using Android's built-in controls if necessary.

The method for activating split-screen mode depends on the device manufacturer and Android version.

## Settings and Diagnostics

Tap the gear icon to open the settings menu.

Available options:

- Diagnostic log.
- Shizuku user identity check.
- Application and developer information.

If the Shizuku connection is lost, system time controls are disabled until the connection is restored.

## Security

Time Control FS uses a restricted set of privileged operations through Shizuku.

The service interface does not provide a general-purpose mechanism for executing arbitrary shell commands.

Time adjustment parameters are validated before operations are performed.

If an operation produces an unconfirmed result, the application warns the user to check system time before repeating the operation.

**Important:** Changing system time may affect other applications, notifications, alarms, calendars, network connections, authentication mechanisms, and data synchronization.

After using the application, it is recommended to restore automatic time detection and verify that the system clock is correct.

## Troubleshooting

| Issue | Recommended Action |
|---|---|
| Shizuku is not connected | Check whether the service is running and permission has been granted |
| Time controls are unavailable | Restore the Shizuku connection |
| Correct time has not been restored | Check automatic time settings in Android system settings |
| Operation result is unconfirmed | Check the system clock before advancing time again |
| Time service is blocked | Close and reopen the application; restart Shizuku if necessary |
| APK cannot be installed over another build | Check APK signing certificate compatibility |

Uninstalling an existing application may result in the loss of saved settings.

## Known Limitations

- The application depends on Shizuku availability and functionality.
- Split-screen support depends on the Android implementation of the specific device.
- Compatibility with all smartphone models and Android versions has not been confirmed.
- Testing Shizuku permission revocation on the test device is limited by the behavior of the installed Shizuku version.
- In rare cases, the actual outcome of an interrupted privileged operation may remain unconfirmed.
- R8 optimization is disabled in version 1.0.0 to ensure stable release build startup.
- Automated test coverage is limited.

## Technology Stack

| Component | Technology |
|---|---|
| Programming language | Kotlin |
| User interface | Android Views, XML |
| Privileged operations | Shizuku UserService |
| Inter-process communication | AIDL |
| Settings storage | SharedPreferences |
| Build system | Gradle |
| Android Gradle Plugin | 9.5.3 |
| Gradle Wrapper | 9.6.0 |
| JDK (Gradle Daemon) | 25 |
| Compile SDK | 37 |
| Target SDK | 37 |
| Min SDK | 30 |
| Shizuku API | 13.1.5 |

## Building from Source

Android Studio, JDK 25, and Android SDK 37 are required to build the application. The JDK version for the Gradle Daemon is specified in gradle/gradle-daemon-jvm.properties. The project has been successfully built using OpenJDK 25.0.4.1.

Clone the repository:

    git clone https://github.com/metilenlc/TimeControlFS.git

Open the TimeControlFS directory in Android Studio and synchronize the Gradle project.

Build the Debug APK on Windows:

    .\gradlew.bat :app:assembleDebug

Build the Debug APK on Linux or macOS:

    ./gradlew :app:assembleDebug

Build output:

    app/build/outputs/apk/debug/app-debug.apk

To create a signed release build, use the Generate Signed Bundle / APK wizard in Android Studio and your own signing key.

The developer's original signing key is not included in the repository.

## Changelog

Version history and major changes are documented in [CHANGELOG.md](CHANGELOG.md).

## License

The original source code of Time Control FS is distributed under the MIT license. The full text is available in [LICENSE](LICENSE).

Third-party components are distributed under their respective licenses. The component list, license texts, and notices are available in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Rights to third-party materials and trademarks remain with their respective owners.

## Author

**METILEN**

- Email: [metilenlc@gmail.com](mailto:metilenlc@gmail.com)
- GitHub: [github.com/metilenlc](https://github.com/metilenlc)

## Disclaimer

Fallout Shelter and the game content shown in the screenshots belong to their respective rights holders. Screenshots are used solely to demonstrate the functionality of Time Control FS. The MIT license does not apply to game content or trademarks. Time Control FS is an independent application and is not affiliated with Bethesda or ZeniMax.

© 2026 METILEN
