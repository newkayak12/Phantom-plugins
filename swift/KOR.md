# Support for Swift

`dev.phantom.swift` · [English](./README.md)

이미 설치된 툴체인(Xcode나 swift.org)으로 Swift를 편집하고 빌드·실행·테스트한다. VS Code의 Swift 확장과 같은 방식이다.
Phantom Language Server Client 플러그인(`lsp4ij`)이 필요하다.

- **편집**: `.swift` 파일은 플러그인의 렉서로 색칠한다(키워드, 보간·raw·여러 줄 문자열, 중첩 주석, 숫자, 속성, `#` 지시문.
  색은 **Settings | Editor | Color Scheme | Swift**). 괄호 짝 맞추기와 줄/블록 주석 처리도 된다. SourceKit-LSP로 자동완성,
  이동, 호버, 진단, 이름 바꾸기, 의미 기반 강조, 코드 접기, 구조(Structure) 뷰와 브레드크럼, 인레이 힌트, 인자 정보, 호출 계층을
  쓴다. Reformat Code는 SourceKit-LSP에 맡기며, SourceKit-LSP는 툴체인의 swift-format(과 `.swift-format` 파일)으로 포맷한다.
  **New | Swift File**로 빈 Swift 파일, SwiftUI 뷰, `XCTestCase`를 만든다. Swift 파일을 열 때 시작하며, 여러 프로젝트를 담은 폴더에서도
  sourcekit-lsp가 파일마다 가장 가까운 상위 `Package.swift`(또는 `compile_commands.json`)를 쓴다.
- **Package.swift 없는 Xcode 프로젝트**: sourcekit-lsp에 빌드 서버가 필요하다. 이런 폴더의 `.swift` 파일에
  **Xcode 빌드 서버 설정**이 나오며, 고른 스킴(`xcodebuild -list`에서 읽으므로 Xcode 필요)으로
  [xcode-build-server](https://github.com/SolaWing/xcode-build-server) `config`를 실행하고 SourceKit-LSP를 다시 시작한다.
  플러그인은 아무것도 설치하지 않으며, xcode-build-server가 없으면 `brew install xcode-build-server`를 안내한다.
- **SwiftPM 실행 구성**: 패키지 디렉터리에서 `swift build`(`--product` 선택), `swift run <제품>`, `swift test`(`--filter`
  선택)를 추가 인수와 함께 실행한다. `swift test` 결과(XCTest, swift-testing)는 테스트 트리에 나온다. 편집 화면을 열면 `swift package describe --type json`에서 실행 제품 목록을 읽는다.
- **디버깅**: `run` 명령의 SwiftPM 실행 구성을 Debug로 실행하면 제품을 빌드해 툴체인의 `lldb-dap`(LLDB 디버그 어댑터)에서
  실행한다. `.swift` 파일에 중단점을 둘 수 있다.
- **iOS 시뮬레이터**(Xcode가 있는 macOS): *iOS Simulator* 도구 창(프로젝트나 세 단계 아래까지의 하위 폴더에 `Package.swift`, `.xcodeproj`, `.xcworkspace`가 있을 때)에 시뮬레이터 목록이 나오고 부팅·종료할 수 있다.
  *iOS Simulator* 실행 구성은 고른 시뮬레이터용으로 `xcodebuild`로 스킴을 빌드하고, `simctl install`로 앱을 설치한 뒤
  `simctl launch --console-pty`로 실행해 앱 출력을 실행 콘솔에 보여 준다.
  편집 화면에서 `xcodebuild -list`로 찾은 스킴을 고르고(직접 입력도 가능), *빌드만 하기*로 설치·실행 없이 빌드만 할 수 있다.
  빌드 출력의 컴파일러 오류·경고·노트는 파일의 해당 줄과 열로 가는 링크가 된다.
  *테스트 실행*을 켜면 대신 `xcodebuild test`(필요하면 대상·클래스·메서드를 `-only-testing`으로 지정)를 실행해 XCTest와
  swift-testing 결과를 테스트 트리에 보여 주며, 실패 위치는 파일의 해당 줄로 가는 링크가 된다.
  Debug로 실행하면 같은 방식으로 빌드·설치한 뒤 `simctl launch --wait-for-debugger`로 앱을 띄우고 툴체인의 `lldb-dap`을
  앱 프로세스에 붙여, `.swift` 파일의 중단점이 시뮬레이터 앱에서 멈춘다. 앱 출력은 디버그 콘솔에 나온다.
- **iOS 기기**(Xcode 15 이상, Debug는 Xcode 16 이상): `xcrun devicectl list devices`로 찾은 페어링된 iOS 기기가 실행 구성의
  실행 대상 목록에 시뮬레이터 다음으로 나오고, *iOS Simulator* 도구 창의 읽기 전용 *기기* 구역에도 나온다. 기기에서는
  Xcode에 설정된 서명 그대로 `xcodebuild -destination id=<UDID> -allowProvisioningUpdates`로 빌드하고(Phantom은 서명 설정을
  바꾸지 않으며, 서명에 실패하면 Xcode의 *Signing & Capabilities*를 열라고 안내한다) `devicectl device install app`으로
  설치한 뒤 `devicectl device process launch --console`로 실행해 앱 출력을 실행 콘솔에 보여 준다. Debug는 `--start-stopped`로
  앱을 띄우고 LLDB의 `device select`·`device process attach`로 `lldb-dap`을 붙인다. 디버그 중에는 앱 출력이 나오지 않는다.
- **편집기에서 테스트 실행**: `XCTestCase` 하위 클래스, 그 `test...` 메서드, swift-testing `@Test` 함수 옆에 실행
  아이콘이 나온다. 패키지에서는 `swift test --filter`, Xcode 프로젝트에서는
  `xcodebuild test -only-testing:<대상>/<클래스>/<메서드>`로 실행한다. 테스트 대상은 파일이 있는 폴더 이름, 스킴과
  시뮬레이터는 기존 *iOS Simulator* 실행 구성에서 가져온다(없으면 프로젝트 이름을 스킴으로). 테스트 트리의 *실패한 테스트
  다시 실행*은 실패한 테스트만 다시 실행한다(Xcode 프로젝트에서는 XCTest 테스트만).
- **편집기에서 실행 파일 실행**: 패키지 `Sources/<대상>` 안의 `@main`과 `main.swift` 첫 줄 옆 실행 아이콘이 `swift run <대상>`을
  실행한다(제품 이름이 대상 이름과 같다고 본다).
- **Xcode 프로젝트 파일**: 에셋 카탈로그 `.imageset`, `.colorset`, `.appiconset`의 `Contents.json`을 열면 이미지(기기·크기·배율·외관별)와
  색 견본을 보여 주는 *미리 보기* 탭이 나오고, 텍스트는 두 번째 탭에 남는다. `.plist`와 `.entitlements` 파일은 XML로 열리며, 자주 쓰는
  Info.plist·권한 키에 빠른 문서가 나온다. XcodeGen `project.yml`(최상위에 `targets`나 `include`가 있는 것)은 Phantom용으로 작성한
  스키마로 최상위·타깃 키를 자동완성하고 검사한다(JSON, YAML 플러그인 필요).
- **툴체인**: `sourcekit-lsp`, `swift`, `lldb-dap`는 **Settings | Languages & Frameworks | Swift**에 지정한 디렉터리, 없으면 macOS의
  `xcrun --find`, 그다음 PATH에서 찾는다.

시작 작업이 없고 네트워크 요청도 하지 않는다. 도구는 Swift 파일을 열거나 실행 구성을 편집하거나 시작할 때만 실행된다.
