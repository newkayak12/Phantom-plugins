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

Android 설정 또는 편집기 배너의 **Android SDK 다운로드**에서 프로젝트의 `compileSdk`를 선택하고 Google SDK
라이선스를 확인할 수 있습니다. 동의하면 해당 SDK 플랫폼, Platform Tools, 해당 API용 정식 Build Tools를 설치합니다.
편집기 배너에서 설치하면 필요한 경우 Gradle의 `sdk.dir`도 설정하고 Android 클래스패스를 동기화합니다.

## 프로젝트 열기

**File | New | Project from Existing Sources**의 **Import project from external model**에 **Android (Gradle)**이
나옵니다(Java 플러그인이 있을 때). Android 프로젝트 폴더나 그 `settings.gradle(.kts)`, `build.gradle(.kts)`(모듈의 빌드
파일이면 빌드 전체)를 Gradle 프로젝트로 열어 Gradle 가져오기가 돌아갑니다.

## 설정 배너

Android 모듈의 파일을 열면 아직 빠진 첫 단계를 배너로 알려 주고, 누르면 그 단계를 합니다.

1. SDK를 찾지 못함: **Android SDK 설정...**이 **Settings | Tools | Android**를 엽니다.
2. SDK는 찾았지만 Gradle이 찾지 못함(`local.properties`에 `sdk.dir`이 없고 `ANDROID_HOME`, `ANDROID_SDK_ROOT`도
   없음): **local.properties에 sdk.dir 쓰기**가 찾은 폴더를 씁니다.
3. 모듈에 **Android SDK and generated classes** 라이브러리가 없음(플러그인 설치 전에 가져온 프로젝트):
   **Android SDK 클래스패스 동기화**
4. 아직 `R.jar`가 없음: **R과 BuildConfig 생성**이 모듈의 `assembleDebug`를 백그라운드에서(취소 가능) 돌리고 끝나면
   클래스패스를 동기화합니다. 빌드가 선언한 것은 여느 Gradle 빌드처럼 내려받을 수 있습니다.

배너는 편집기가 열릴 때 파일만 읽고, 링크를 누르기 전에는 아무것도 실행하지 않습니다.

## 코드 분석

Phantom의 Gradle 가져오기는 Android Gradle 플러그인을 알지 못하므로, Gradle 가져오기가 끝날 때마다(그리고
**Tools | Android SDK 클래스패스 동기화**로) `build.gradle(.kts)`가 `com.android.application`이나
`com.android.library`를 적용하거나 `src/main/AndroidManifest.xml`이 있는(컨벤션 플러그인으로 설정한) 모듈에 다음을
넣습니다.

- 모듈 라이브러리 **Android SDK and generated classes**: `platforms/android-<compileSdk>/android.jar`(없으면 설치된
  가장 새 플랫폼)와 `build/intermediates`에 있는 debug 변형의 `R.jar`
- `src/main`, `src/debug`, `src/test`, `src/androidTest`(`java`, `kotlin`) 소스 폴더와 `build/generated`의 debug 변형
  `buildConfig`, AIDL, 어노테이션 프로세서, KSP 생성 소스
- 모듈 라이브러리 **Android dependencies**: debug(또는 `<flavor>Debug`) 컴파일 클래스패스, 곧 AndroidX와 그 밖의 모든
  의존성(AAR은 `classes.jar`). 이를 위해 프로젝트의 Gradle 래퍼와 JDK를 백그라운드에서(취소 가능, Run 도구 창에 표시)
  init 스크립트와 함께 실행해 Android Gradle 플러그인의 아티팩트 변환으로 `debugCompileClasspath`를 해석합니다. 빌드가
  선언한 의존성은 여느 Gradle 빌드처럼 내려받을 수 있습니다.

`R`과 `BuildConfig`는 앱을 한 번 빌드(`assembleDebug`나 설정 배너의 **R과 BuildConfig 생성**)하고 클래스패스를 동기화하면 해석됩니다. 프로젝트 하위 폴더의
Gradle 빌드는 각자의 `local.properties`와 버전 카탈로그를 씁니다. 모듈마다 무엇을 넣었는지는 `idea.log`에
`dev.phantom.android` 범주의 INFO로 남습니다.

## Android 도구 창

루트나 한 단계 아래 폴더의 `build.gradle(.kts)` 또는 `gradle/libs.versions.toml`에 `com.android.application`이나
`com.android.library`가 있는 프로젝트에서 **Android** 도구 창이 나타납니다.

- **기기**: `adb devices -l`의 기기와 `emulator -list-avds`의 가상 기기, 실행 중인 에뮬레이터의 시리얼을 보여 줍니다.
  **에뮬레이터 시작**은 선택한 가상 기기를 켜고(IDE를 닫아도 계속 실행), **에뮬레이터 종료**는 선택한 에뮬레이터를 끄며,
  **Wi-Fi로 연결...**은 `adb connect host:port`를 실행합니다. **새로 고침**은 목록을 다시 읽습니다.
- **Logcat**: **시작**을 누르면 선택한 기기의 `adb logcat`을 보여 줍니다. 패키지 이름을 넣으면 그 앱 프로세스만 보여
  줍니다(시작을 누를 때 찾으므로 앱이 다시 시작되면 시작을 다시 누르세요). **수준**과 **텍스트**는 이미 나온 줄과 이후
  줄을 거릅니다.

SDK 도구는 도구 창을 열거나 버튼을 누를 때만 실행됩니다. SDK 설치를 요청하면 Google의 Android 저장소에 연결합니다.
시작 작업이나 데이터 수집은 없습니다.

## Composable 함수 호출

Kotlin 플러그인이 있으면 `@Composable` 함수 호출(`Text`, `Column`, `item {}`)이 Android Studio처럼 따로 색칠됩니다:
**Settings | Editor | Color Scheme | Compose | Composable function call**. `androidx.compose`에서 가져오는 Kotlin 파일만
편집기 하이라이트 단계에서 검사합니다.

## Android App 실행 구성

**Run | Edit Configurations | + | Android App**에 Gradle 모듈(`:app`), 빌드 변형(`debug`), 필요하면 기기 시리얼(비우면
연결된 유일한 기기)을 넣습니다. **Run**은

1. IDE의 Gradle 지원으로 `<모듈>:install<Variant>`를 실행하고(출력은 Run 도구 창), `ANDROID_SERIAL`을 고른 기기로
   맞춥니다.
2. `build/intermediates/merged_manifests`의 병합 매니페스트에서 실행 액티비티(`MAIN` + `LAUNCHER`)를 읽습니다.
3. `adb shell am start -n`으로 시작합니다.

**Debug**는 `-D`로 액티비티를 시작해 앱이 디버거를 기다리게 하고, `adb forward tcp:0 jdwp:<pid>`로 로컬 포트를 앱의
JDWP에 연결한 뒤 Remote JVM Debug 세션을 붙입니다. 디버그에는 Java 플러그인이 필요하고 Run에는 필요 없습니다.

병합 매니페스트는 기본 빌드 경로에 있어야 합니다. settings에서 `projectDir`로 옮긴 모듈은 찾지 못합니다.
