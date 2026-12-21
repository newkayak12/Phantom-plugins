# Support for Swift 변경 이력

## 미배포

- SwiftPM 실행 구성을 Debug로 실행하면 lldb-dap으로 디버깅한다. (#390)
- iOS Simulator 도구 창에서 시뮬레이터를 보고 부팅·종료하며, iOS Simulator 실행 구성으로 앱을 빌드해 시뮬레이터에서 실행한다. (#391)

## 0.1.0 (2026-12-21)

- Package.swift, .xcodeproj, .xcworkspace가 있는 프로젝트에서 Swift 파일을 SourceKit-LSP로 편집하고, SwiftPM 실행 구성으로 swift build, run, test를 실행한다. (#388)
