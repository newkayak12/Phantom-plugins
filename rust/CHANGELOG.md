# Support for Rust 변경 이력

## 미배포

## 0.1.2 (2026-12-24)

- `cargo run`과 `cargo test`를 lldb-dap로 디버그한다. 중단점에서 멈추고 `String`, `Vec` 값을 읽기 쉽게 보여 준다(macOS, Linux). (#437)

## 0.1.1 (2026-12-24)

- 테스트 하나의 실행 아이콘이 이름이 같은 말로 시작하는 다른 테스트까지 실행하지 않는다(`--exact`). (#435)
- `[[bin]]`에서 이름이나 경로를 바꾼 바이너리도 `fn main` 아이콘으로 실행된다. (#435)
- `cargo test` 트리에서 테스트가 다른 테스트 바이너리 아래에 나타날 수 있던 문제를 고치고, 실패한 `#[should_panic]` 테스트의 출력을 보여 준다. `--nocapture --test-threads=1`로 실행한 테스트도 트리에 나온다. (#435)
- `tests/api/foo.rs`처럼 여러 파일로 된 테스트의 실행 아이콘이 맞는 경로(`foo::...`)를 쓴다. (#435)
- rust-analyzer 컴포넌트 없이 rustup 프록시만 있으면 PATH의 다른 rust-analyzer를 쓰고, 그것도 없으면 설치 방법을 안내한다. (#435)
- 툴체인 디렉터리를 바꾸면 rust-analyzer가 바로 다시 시작한다. (#435)
- `quote!`의 `#name`이 잘못된 문자로 표시되지 않고, 따옴표가 든 문자·raw 문자열·주석이 있는 속성도 제대로 색칠된다. (#435)

## 0.1.0 (2026-12-24)

- 새 플러그인. `.rs` 파일을 자체 렉서로 색칠하고 괄호 짝 맞추기와 주석 처리를 하며, 설치된 rust-analyzer로 자동완성, 이동, 호버, 진단, 이름 바꾸기, 인레이 힌트, rustfmt 포맷을 쓴다. (#428)
- Cargo 실행 구성으로 `cargo build`, `cargo run`, `cargo test`를 실행하고, `cargo test` 결과를 테스트 트리에 보여 준다. `fn main`과 테스트 옆 여백 아이콘에서 바로 실행한다. (#428)
- Cargo.toml이나 그것이 있는 폴더를 열 수 있고, Project from Existing Sources의 Import project from external model에 "Rust (Cargo)"가 나온다. (#428)
