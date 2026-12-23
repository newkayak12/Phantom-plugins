# Support for Swift 변경 이력

## 미배포

## 0.1.7 (2026-12-23)

- Swift 파일에서 SourceKit-LSP의 코드 접기와 함수 인자 정보(Parameter Info)를 쓸 수 있다. New | Swift File로 빈 Swift 파일, SwiftUI 뷰, XCTestCase를 만들고, 패키지 실행 대상의 @main이나 main.swift 옆 실행 아이콘이 그 대상의 swift run 실행 구성을 만든다. (#414)

## 0.1.6 (2026-12-23)

- iOS Simulator 실행 구성에 "테스트 실행"이 생겨 xcodebuild test 결과(XCTest, swift-testing)를 테스트 트리에 보여 주고, 실패 위치(파일:줄)를 누르면 소스가 열린다. XCTestCase 클래스, test 메서드, @Test 함수 옆 실행 아이콘이 패키지에서는 swift test --filter, Xcode 프로젝트에서는 xcodebuild test -only-testing으로 그 테스트만 실행하고, 실패한 테스트만 다시 실행할 수 있다. (#412)

## 0.1.5 (2026-12-23)

- iOS Simulator 실행 구성을 Debug로 실행하면 앱을 빌드·설치한 뒤 디버거를 기다리게 띄우고 툴체인의 lldb-dap을 붙여, .swift 파일의 중단점이 시뮬레이터 앱에서 멈춘다. 앱 콘솔 출력은 디버그 콘솔에 나온다. (#410)

## 0.1.4 (2026-12-23)

- iOS Simulator 실행 구성 편집 화면이 xcodebuild -list로 스킴 목록을 보여 주고, "빌드만 하기"로 설치·실행 없이 빌드할 수 있다. 빌드 출력의 오류·경고·노트(파일:줄:열)를 누르면 해당 위치가 열린다. (#408)

## 0.1.3 (2026-12-22)

- 로컬 Swift 패키지를 연결한 XcodeGen(project.yml) 앱처럼 패키지 대상 폴더 밖에 있는 앱 파일에도 "Xcode 빌드 서버 설정" 배너가 나오고, .xcodeproj가 없으면 "Xcode 프로젝트 생성"으로 xcodegen generate를 실행한 뒤 빌드 서버를 설정한다. SourceKit-LSP에 백그라운드 인덱싱을 요청해 로컬 패키지 모듈을 swift build 없이 준비한다. (#405)

## 0.1.2 (2026-12-22)

- Package.swift 없이 .xcodeproj나 .xcworkspace만 있는 폴더의 Swift 파일에 "Xcode 빌드 서버 설정" 배너가 나오고, 누르면 스킴을 골라 xcode-build-server를 설정한 뒤 SourceKit-LSP를 다시 시작한다. (#401)
- SwiftPM 실행 구성의 test 명령이 swift test 결과(XCTest, swift-testing)를 테스트 트리에 보여 준다. (#401)
- Xcode나 툴체인을 IDE 실행 중에 설치해도 재시작 없이 sourcekit-lsp, swift, lldb-dap를 찾는다. (#401)
- iOS Simulator 실행 구성이 다른 스킴으로 빌드해 둔 앱 대신 선택한 스킴의 앱을 설치·실행한다. (#401)

## 0.1.1 (2026-12-21)

- Swift 파일을 SourceKit-LSP 없이도 키워드, 문자열(보간·raw·여러 줄), 주석, 숫자, 속성, 지시문별로 색칠하고, 괄호 짝 맞추기와 주석 처리를 지원한다. 여러 프로젝트를 담은 폴더를 열어도 하위 폴더의 패키지로 SourceKit-LSP가 동작한다. (#395)

## 0.1.0 (2026-12-21)

- SwiftPM 실행 구성을 Debug로 실행하면 lldb-dap으로 디버깅한다. (#390)
- iOS Simulator 도구 창에서 시뮬레이터를 보고 부팅·종료하며, iOS Simulator 실행 구성으로 앱을 빌드해 시뮬레이터에서 실행한다. (#391)
- Package.swift, .xcodeproj, .xcworkspace가 있는 프로젝트에서 Swift 파일을 SourceKit-LSP로 편집하고, SwiftPM 실행 구성으로 swift build, run, test를 실행한다. (#388)
