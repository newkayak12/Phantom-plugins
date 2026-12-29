# Support for Android 변경 이력

## 미배포

## 0.1.7 (2026-12-29)

- Phantom의 Android 설정이나 편집기 배너에서 Google의 Android SDK를 다운로드하고, 설치 후 프로젝트의 클래스패스를 동기화할 수 있다. (#446)

## 0.1.6 (2026-12-24)

- Android 모듈의 파일에 아직 빠진 설정 단계를 배너로 보여 주고 누르면 처리한다: SDK가 없으면 설정을 열고, Gradle이 SDK를 못 찾으면 찾은 SDK를 `local.properties`의 `sdk.dir`에 쓰고, 클래스패스가 없으면 동기화하고, `R.jar`가 없으면 `assembleDebug`를 백그라운드에서 돌린 뒤 동기화한다. (#431)
- Project from Existing Sources의 Import project from external model에 "Android (Gradle)"가 나와, Android 프로젝트 폴더나 Gradle 설정·빌드 파일을 Gradle 프로젝트로 연다(Java 플러그인이 있을 때). (#431)

## 0.1.5 (2026-12-23)

- Android 모듈을 빌드 파일의 플러그인 id뿐 아니라 `src/main/AndroidManifest.xml`로도 알아봐, 컨벤션 플러그인(build-logic)으로 Android Gradle 플러그인을 적용한 모듈도 소스 폴더와 클래스패스를 받는다. 소스 세트가 없는 모듈에는 모듈 폴더를 콘텐츠 루트로 넣고(`build` 제외), 어떤 모듈에 무엇을 넣었는지 idea.log(`dev.phantom.android`)에 남긴다. (#421)

## 0.1.4 (2026-12-22)

- Kotlin 플러그인이 있으면 `@Composable` 함수 호출(`Text`, `Column`, `item {}` 등)을 Android Studio처럼 "Composable function call" 색으로 칠한다. 색은 Settings | Editor | Color Scheme | Compose에서 바꾼다. (#404)

## 0.1.3 (2026-12-22)

- 의존성 해석 init 스크립트가 각 프로젝트에서 자기 구성만 해석해, Gradle이 폐기 예정으로 경고하는 다른 프로젝트 구성 해석과 실행 중 `Task.project` 사용이 없어졌다. 가져오기가 끝나면 가져온 Gradle 빌드만 다시 해석하고, 같은 빌드를 동시에 두 번 돌리지 않으며, 임시 스크립트를 지운다. AAR의 classes jar를 얻지 못하면 AAR을 말없이 빼는 대신 경고를 남긴다. (#399)

## 0.1.2 (2026-12-22)

- Gradle 가져오기 뒤(그리고 Android SDK 클래스패스 동기화로) 프로젝트의 Gradle로 debug 컴파일 클래스패스를 해석해 모듈 라이브러리 "Android dependencies"에 넣어, AndroidX와 다른 의존성(AAR 포함)이 Kotlin·Java 코드에서 해석된다. (#397)

## 0.1.1 (2026-12-21)

- Gradle 가져오기 뒤(그리고 Tools | Android SDK 클래스패스 동기화로) Android 모듈에 compileSdk의 `android.jar`, debug 변형의 `R.jar`, 소스 폴더와 생성 소스를 넣어 `android.*`와 `R` 클래스가 해석되고 완성된다. (#394)

## 0.1.0 (2026-12-21)

- Android App 실행 구성: Gradle `install<Variant>`로 설치하고 병합 매니페스트의 실행 액티비티를 `adb`로 시작한다. Debug는 `adb forward`로 Java 디버거를 앱에 붙인다. (#389)
- 새 플러그인: Android SDK와 Android Gradle 프로젝트를 찾고, Android 도구 창에서 기기·에뮬레이터 목록, 에뮬레이터 시작·종료, Wi-Fi 연결, 앱·수준·텍스트로 거른 logcat을 보여 준다. (#387)
