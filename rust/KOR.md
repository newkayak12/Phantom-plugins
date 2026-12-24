# Support for Rust

`dev.phantom.rust` · [English](./README.md)

이미 설치된 툴체인(rustup)으로 Rust를 편집하고 빌드·실행·테스트한다. 언어 기능은 rust-analyzer가 맡는다.
Phantom Language Server Client 플러그인(`lsp4ij`)이 필요하다.

- **편집**: `.rs` 파일은 플러그인의 렉서로 색칠한다(키워드, 이스케이프가 있는 문자열, raw 문자열 `r#"..."#`, 바이트·C 문자열,
  문자, 라이프타임, 중첩 블록 주석, 문서 주석, 타입 접미사가 붙은 숫자, 속성 `#[...]`, 매크로 호출 `name!`. 색은
  **Settings | Editor | Color Scheme | Rust**). 괄호 짝 맞추기와 줄/블록 주석 처리도 된다. rust-analyzer로 자동완성, 이동, 호버,
  진단, 이름 바꾸기, 의미 기반 강조, 인레이 힌트, 코드 접기, 인자 정보를 쓴다. Reformat Code는 rust-analyzer에 맡기며,
  rust-analyzer는 rustfmt(와 `rustfmt.toml`)로 포맷한다. `.rs` 파일을 열 때 시작하고 파일 위쪽의 가장 가까운 `Cargo.toml`을
  쓴다. 최상위에 `Cargo.toml`이 없는 폴더에서는 세 단계 아래까지의 패키지를 넘겨 준다.
- **Cargo 실행 구성**: 패키지 디렉터리에서 `cargo build`, `cargo run`, `cargo test`를 `--package`, `--bin`(build와 run),
  테스트 필터(test), 추가 인수와 함께 실행한다. 편집 화면을 열면 `cargo metadata --format-version 1 --no-deps`에서 워크스페이스의
  패키지와 바이너리 목록을 읽는다. `cargo test` 결과는 테스트 바이너리마다 한 노드로 테스트 트리에 나오며, 실패한 테스트에는
  캡처된 출력과 panic 메시지가 붙는다.
- **디버깅**: `cargo run`이나 `cargo test` 실행 구성 또는 실행 아이콘에서 Debug를 고르면 빌드한 뒤 바이너리나 필터에 맞는 테스트가
  있는 첫 테스트 바이너리를 lldb-dap로 실행한다. 중단점과 단계 실행을 쓸 수 있고, `String`, `Vec` 같은 std 값은 툴체인의 LLDB
  포매터로 읽기 쉽게 나온다. macOS에서는 Xcode나 Command Line Tools에 lldb-dap가 있고, Linux에서는 LLVM의 것을 PATH에 두어야
  한다. Windows에서는 쓸 수 없다.
- **실행 아이콘**: `src/main.rs`, `src/bin/<이름>.rs`, `src/bin/<이름>/main.rs`, `[[bin]]`의 `path` 파일의 `fn main`은 `cargo run --bin <이름>`을,
  `#[test]` 함수(`#[tokio::test]` 등 포함)와 테스트 모듈은 `cargo test <경로>`(예: `net::client::tests::connects`)를 실행한다.
  테스트 하나는 `--exact`로 실행한다.
- **도구**: rust-analyzer와 cargo는 **Settings | Languages & Frameworks | Rust**에 지정한 디렉터리, 없으면 `~/.cargo/bin`,
  그다음 PATH에서 찾는다. 플러그인은 아무것도 설치하거나 내려받지 않으며, rust-analyzer가 없으면
  `rustup component add rust-analyzer`를 안내한다.

아직 없음: 실패한 테스트 다시 실행, 테스트 트리에서 소스로 이동.
