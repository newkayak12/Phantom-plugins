# Support for Swift 변경 이력

## 미배포

## 0.2.4 (2026-12-29)

- iOS 실행 구성이 Xcode 프로젝트와 앱 스킴을 찾고, 빌드 후 앱을 찾거나 설치하지 못한 이유를 안내한다. (#445)
- iOS 시뮬레이터에서 앱을 실행하면 선택한 기기의 화면이 Device Hub 또는 Simulator에서 열린다. (#445)
- 최신 iOS SDK에서 SwiftUI Preview 호스트가 실행되고, 심볼릭 링크를 통해 연 소스도 미리 볼 수 있다. (#445)
- 최신 Swift Testing의 macOS 출력에서 테스트 상태와 실패 상세 내용을 읽는다. (#445)

## 0.2.3 (2026-12-24)

- 툴체인 디렉터리를 바꾸면 SourceKit-LSP가 바로 다시 시작한다. (#438)

## 0.2.2 (2026-12-24)

- Package.swift 없는 Xcode 프로젝트의 배너가 "코드 인사이트 설정"으로 바뀌어, xcode-build-server 없이 고른 스킴을 한 번 빌드해 compile_commands.json을 쓰고 SourceKit-LSP 기능(완성, 이동, 진단)을 켠다. 프로젝트 파일이 바뀌면 "코드 인사이트 새로 고침"을 제안한다. 이미 buildServer.json이 있는 프로젝트는 그대로 둔다. (#425)

## 0.2.1 (2026-12-24)

- Package.swift, .xcodeproj, .xcworkspace가 있는 폴더를 Swift 프로젝트로 알린다. Java 플러그인이 설치된 Phantom에서는 File > New > Project from Existing Sources > Import project from external model 목록에 Swift가 나타나고, 고르면 File > Open과 같게 폴더를 연다. (#424)


## 0.2.0 (2026-12-23)

- macOS(전체 Xcode)에서 #Preview와 PreviewProvider 옆 여백 아이콘이 SwiftUI Preview 도구 창을 열고, 고른 미리 보기를 고른 iOS 시뮬레이터에서 실행해 화면을 보여 준다. 클릭과 스크롤이 앱에 전달된다. Swift 패키지와 Xcode 프로젝트·워크스페이스를 지원한다. (#420)
- 파일을 저장하면 그 파일만 다시 컴파일해 실행 중인 앱에 주입하고, 같은 파일의 다른 미리 보기는 다시 빌드하지 않고 바꾼다. 주입에 실패하면 다시 빌드하고 다시 실행한다. 컴파일 오류는 도구 창에 보여 준다. (#420)

## 0.1.9 (2026-12-23)

- 연결된 iOS 기기가 iOS 실행 구성의 실행 대상 목록과 iOS Simulator 도구 창의 기기 구역에 나오고, 기기를 고르면 Xcode에 설정된 서명 그대로 빌드·설치·실행해 앱 출력을 실행 콘솔에 보여 준다. 서명에 실패하면 Xcode의 Signing & Capabilities를 열라고 안내한다. (#418)
- 기기에서도 Debug로 실행하면 앱을 멈춘 채 띄우고 lldb-dap을 붙여 .swift 중단점에서 멈춘다(Xcode 16 이상). (#418)

## 0.1.8 (2026-12-23)

- 에셋 카탈로그의 .imageset, .colorset, .appiconset 안 Contents.json을 열면 이미지(기기·크기·배율·외관별)와 색 견본을 보여 주는 미리 보기 탭이 먼저 나오고, 텍스트 편집기는 두 번째 탭에 남는다. (#416)
- Info.plist 같은 .plist와 .entitlements 파일이 XML로 열리고, 자주 쓰는 Info.plist·권한 키에 빠른 문서(Quick Documentation)가 나온다. (#416)
- XcodeGen project.yml에서 최상위 키와 타깃 키를 자동완성하고, 모르는 키나 잘못된 타깃 종류를 표시한다. (#416)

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
