# Support for Android

`dev.phantom.android` · [한국어](./KOR.md)

Works with Android apps built with Gradle, using the Android SDK already installed on this machine. It does not replace
Android Studio's Android plugin: there is no layout editor, resource intelligence, APK analyzer or profiler.

## Android SDK

The SDK is the first existing folder of:

1. the path in **Settings | Tools | Android**,
2. `sdk.dir` in the project's `local.properties`,
3. `ANDROID_HOME`, then `ANDROID_SDK_ROOT`,
4. Android Studio's default folder (`~/Library/Android/sdk` on macOS, `~/Android/Sdk` on Linux,
   `%LOCALAPPDATA%\Android\Sdk` on Windows).

Install or update SDK packages with Android Studio or `sdkmanager`; the plugin downloads nothing.

## Android tool window

The **Android** tool window appears in projects whose root or first-level `build.gradle(.kts)` or
`gradle/libs.versions.toml` names `com.android.application` or `com.android.library`.

- **Devices**: devices from `adb devices -l` and virtual devices from `emulator -list-avds`, with the serial a running
  emulator uses. **Start Emulator** starts the selected virtual device (it keeps running when the IDE closes),
  **Stop Emulator** stops the selected emulator, **Connect over Wi-Fi...** runs `adb connect host:port`.
  **Refresh** reads the lists again.
- **Logcat**: **Start** streams `adb logcat` of the selected device. A package name shows only that app's process
  (found when you press Start; after the app restarts, press Start again). **Level** and **Text** filter the lines
  already shown and the ones that follow.

The SDK tools run only when the tool window opens or a button is pressed. The plugin has no startup activity, makes no
network requests and collects nothing.

Not yet: a run/debug configuration (Gradle `install<Variant>`, launching the activity, attaching the debugger through
`adb forward`).
