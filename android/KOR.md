# Support for Android

`dev.phantom.android` · [English](./README.md)

이 컴퓨터에 설치된 Android SDK로 Gradle Android 앱을 다룹니다. Android Studio의 Android 플러그인을 대신하지는 않습니다.
레이아웃 편집기, 리소스 분석, APK 분석기, 프로파일러는 없습니다.

## Android SDK

다음 중 처음으로 있는 폴더를 SDK로 씁니다.

1. **Settings | Tools | Android**에 지정한 경로
2. 프로젝트 `local.properties`의 `sdk.dir`
3. `ANDROID_HOME`, 그다음 `ANDROID_SDK_ROOT`
4. Android Studio 기본 폴더(macOS `~/Library/Android/sdk`, Linux `~/Android/Sdk`, Windows
   `%LOCALAPPDATA%\Android\Sdk`)

SDK 패키지 설치와 업데이트는 Android Studio나 `sdkmanager`로 합니다. 플러그인은 아무것도 내려받지 않습니다.

## Android 도구 창

루트나 한 단계 아래 폴더의 `build.gradle(.kts)` 또는 `gradle/libs.versions.toml`에 `com.android.application`이나
`com.android.library`가 있는 프로젝트에서 **Android** 도구 창이 나타납니다.

- **기기**: `adb devices -l`의 기기와 `emulator -list-avds`의 가상 기기, 실행 중인 에뮬레이터의 시리얼을 보여 줍니다.
  **에뮬레이터 시작**은 선택한 가상 기기를 켜고(IDE를 닫아도 계속 실행), **에뮬레이터 종료**는 선택한 에뮬레이터를 끄며,
  **Wi-Fi로 연결...**은 `adb connect host:port`를 실행합니다. **새로 고침**은 목록을 다시 읽습니다.
- **Logcat**: **시작**을 누르면 선택한 기기의 `adb logcat`을 보여 줍니다. 패키지 이름을 넣으면 그 앱 프로세스만 보여
  줍니다(시작을 누를 때 찾으므로 앱이 다시 시작되면 시작을 다시 누르세요). **수준**과 **텍스트**는 이미 나온 줄과 이후
  줄을 거릅니다.

SDK 도구는 도구 창을 열거나 버튼을 누를 때만 실행됩니다. 시작 작업, 네트워크 요청, 수집은 없습니다.

아직 없음: 실행/디버그 구성(Gradle `install<Variant>`, 액티비티 실행, `adb forward`로 디버거 연결).
