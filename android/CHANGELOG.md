# Support for Android 변경 이력

## 미배포

## 0.1.1 (2026-12-21)

- Gradle 가져오기 뒤(그리고 Tools | Android SDK 클래스패스 동기화로) Android 모듈에 compileSdk의 `android.jar`, debug 변형의 `R.jar`, 소스 폴더와 생성 소스를 넣어 `android.*`와 `R` 클래스가 해석되고 완성된다. (#394)

## 0.1.0 (2026-12-21)

- Android App 실행 구성: Gradle `install<Variant>`로 설치하고 병합 매니페스트의 실행 액티비티를 `adb`로 시작한다. Debug는 `adb forward`로 Java 디버거를 앱에 붙인다. (#389)
- 새 플러그인: Android SDK와 Android Gradle 프로젝트를 찾고, Android 도구 창에서 기기·에뮬레이터 목록, 에뮬레이터 시작·종료, Wi-Fi 연결, 앱·수준·텍스트로 거른 logcat을 보여 준다. (#387)
