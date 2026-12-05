# Support for Gradle 변경 이력

## 미배포

## 0.1.3 (2026-12-05)

- 한국어 IDE에서 Gradle 플러그인의 메뉴, 대화상자, 알림과 메시지가 한국어로 나온다. (#304)

## 0.1.2 (2026-12-02)

- 한국어 IDE에서 플러그인 설명이 한국어로 나온다. (#225)
## 0.1.1 (2026-11-26)

- 마켓플레이스에서 설치하면 "Failed to load the plugin descriptor"로 실패하던 문제를 고쳤다. Gradle tooling 모듈의 설명 파일을 플러그인 jar에도 넣는다. (#148)

## 0.1.0 (2026-11-25)

- 타 IDE 262.10968.63의 Gradle 플러그인(`plugins/gradle`)에서 갈라져 나온 첫 판. id는 `dev.phantom.gradle-core`이고 `com.intellij.gradle`는 별칭으로 남는다. Gradle 기능은 Phantom에 번들되던 플러그인과 같다. 사용 통계 수집기가 빠졌고, Kotlin 빌드 스크립트 완성(`intellij.gradle.completion.kotlin`)은 들어 있지 않다.
