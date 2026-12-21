# Support for Swift

`dev.phantom.swift` · [English](./README.md)

이미 설치된 툴체인(Xcode나 swift.org)으로 Swift를 편집하고 빌드·실행·테스트한다. VS Code의 Swift 확장과 같은 방식이다.
Phantom Language Server Client 플러그인(`lsp4ij`)이 필요하다.

- **편집**: `.swift` 파일은 플러그인의 렉서로 색칠한다(키워드, 보간·raw·여러 줄 문자열, 중첩 주석, 숫자, 속성, `#` 지시문.
  색은 **Settings | Editor | Color Scheme | Swift**). 괄호 짝 맞추기와 줄/블록 주석 처리도 된다. SourceKit-LSP로 자동완성,
  이동, 호버, 진단, 이름 바꾸기, 포맷, 의미 기반 강조를 쓴다. Swift 파일을 열 때 시작하며, 여러 프로젝트를 담은 폴더에서도
  sourcekit-lsp가 파일마다 가장 가까운 상위 `Package.swift`(또는 `compile_commands.json`)를 쓴다.
- **SwiftPM 실행 구성**: 패키지 디렉터리에서 `swift build`(`--product` 선택), `swift run <제품>`, `swift test`(`--filter`
  선택)를 추가 인수와 함께 실행한다. 편집 화면을 열면 `swift package describe --type json`에서 실행 제품 목록을 읽는다.
- **디버깅**: `run` 명령의 SwiftPM 실행 구성을 Debug로 실행하면 제품을 빌드해 툴체인의 `lldb-dap`(LLDB 디버그 어댑터)에서
  실행한다. `.swift` 파일에 중단점을 둘 수 있다.
- **iOS 시뮬레이터**(Xcode가 있는 macOS): *iOS Simulator* 도구 창(프로젝트나 세 단계 아래까지의 하위 폴더에 `Package.swift`, `.xcodeproj`, `.xcworkspace`가 있을 때)에 시뮬레이터 목록이 나오고 부팅·종료할 수 있다.
  *iOS Simulator* 실행 구성은 고른 시뮬레이터용으로 `xcodebuild`로 스킴을 빌드하고, `simctl install`로 앱을 설치한 뒤
  `simctl launch --console-pty`로 실행해 앱 출력을 실행 콘솔에 보여 준다.
- **툴체인**: `sourcekit-lsp`, `swift`, `lldb-dap`는 **Settings | Languages & Frameworks | Swift**에 지정한 디렉터리, 없으면 macOS의
  `xcrun --find`, 그다음 PATH에서 찾는다.

시작 작업이 없고 네트워크 요청도 하지 않는다. 도구는 Swift 파일을 열거나 실행 구성을 시작할 때만 실행된다.

아직 없음: 테스트 트리에
`swift test` 결과 표시, 시뮬레이터 앱 디버깅.
