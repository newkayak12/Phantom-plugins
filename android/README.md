# Support for Android

`dev.phantom.android` · [한국어](./KOR.md)

Works with Android apps built with Gradle, using the Android SDK. It does not replace
Android Studio's Android plugin: there is no layout editor, resource intelligence, APK analyzer or profiler.

## Android SDK

The SDK is the first existing folder of:

1. the path in **Settings | Tools | Android**,
2. `sdk.dir` in the project's `local.properties`,
3. `ANDROID_HOME`, then `ANDROID_SDK_ROOT`,
4. Android Studio's default folder (`~/Library/Android/sdk` on macOS, `~/Android/Sdk` on Linux,
   `%LOCALAPPDATA%\Android\Sdk` on Windows).

Use **Download Android SDK** in Android settings or in an Android editor's setup banner. Choose your project's
`compileSdk`, then review and accept Google's SDK license. Phantom downloads the selected SDK platform, Platform Tools
and the latest available stable Build Tools for that API level. The editor action also configures the Gradle build when
`sdk.dir` is missing and syncs the Android classpath.

## Opening a project

**File | New | Project from Existing Sources** lists **Android (Gradle)** under **Import project from external model**
(with the Java plugin). It takes an Android project folder or its `settings.gradle(.kts)` or `build.gradle(.kts)`
(a module's build file opens the whole build) and opens it as a Gradle project, so the Gradle import runs.

## Setup banner

In files of an Android module, a banner names the first step still missing and does it when clicked:

1. no SDK found: **Set Android SDK...** opens **Settings | Tools | Android**;
2. the SDK was found but Gradle cannot find it (no `sdk.dir` in `local.properties`, no `ANDROID_HOME` or
   `ANDROID_SDK_ROOT`): **Write sdk.dir to local.properties** writes the found folder;
3. the module has no **Android SDK and generated classes** library (a project imported before the plugin was
   installed): **Sync Android SDK Classpath**;
4. there is no `R.jar` yet: **Generate R and BuildConfig** runs `assembleDebug` of the module in the background
   (cancellable) and syncs the classpath afterwards. Gradle may download what the build declares, as any Gradle build
   does.

The banner only reads files, when an editor opens; nothing runs until a link is clicked.

## Code insight

Phantom's Gradle import does not understand the Android Gradle plugin, so after every Gradle import (and from
**Tools | Sync Android SDK Classpath**) each module whose `build.gradle(.kts)` applies `com.android.application` or
`com.android.library`, or that has `src/main/AndroidManifest.xml` (a module configured by a convention plugin), gets:

- a module library **Android SDK and generated classes** with `platforms/android-<compileSdk>/android.jar` (the
  newest installed platform when that one is missing) and the debug variant's `R.jar` from `build/intermediates`;
- source folders for `src/main`, `src/debug`, `src/test` and `src/androidTest` (`java` and `kotlin`) and the debug
  variant's generated `buildConfig`, AIDL, annotation processor and KSP sources in `build/generated`;
- a module library **Android dependencies** with the debug (or `<flavor>Debug`) compile classpath: AndroidX and every
  other dependency, an AAR as its `classes.jar`. To get it, the plugin runs the project's own Gradle wrapper and JDK in
  the background (cancellable, shown in the Run tool window) with an init script that resolves
  `debugCompileClasspath` through the Android Gradle plugin's artifact transforms. Gradle may download dependencies
  the build declares, as any Gradle build does.

`R` and `BuildConfig` resolve once the app has been built (`assembleDebug`, or the setup banner's **Generate R and
BuildConfig**) and the classpath synced. Gradle builds
in subfolders of the project each use their own `local.properties` and version catalog. What each module received is
logged at INFO under `dev.phantom.android` in `idea.log`.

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

The SDK tools run only when the tool window opens or a button is pressed. The SDK installer contacts Google's Android
repository when requested. The plugin has no startup activity and collects nothing.

## Composable function calls

With the Kotlin plugin, calls to `@Composable` functions (`Text`, `Column`, `item {}`) get their own color, as in
Android Studio: **Settings | Editor | Color Scheme | Compose | Composable function call**. Only Kotlin files that
import from `androidx.compose` are checked, during the editor's highlighting pass.

## Android App run configuration

**Run | Edit Configurations | + | Android App** takes a Gradle module (`:app`), a build variant (`debug`) and,
optionally, a device serial (empty: the only connected device). **Run**:

1. runs `<module>:install<Variant>` through the IDE's Gradle support (output in the Run tool window), with
   `ANDROID_SERIAL` set to the chosen device;
2. reads the launcher activity (`MAIN` + `LAUNCHER`) from the variant's merged manifest in
   `build/intermediates/merged_manifests`;
3. starts it with `adb shell am start -n`.

**Debug** starts the activity with `-D` (the app waits for the debugger), forwards a local port to the app's JDWP
endpoint with `adb forward tcp:0 jdwp:<pid>` and attaches a Remote JVM Debug session to it. Debugging needs the Java
plugin; Run does not.

The merged manifest must be at the default build path; a module moved with `projectDir` in settings is not found.
