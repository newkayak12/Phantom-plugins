# Support for Rust 변경 이력

## 미배포

## 0.1.0 (2026-12-24)

- 새 플러그인. `.rs` 파일을 자체 렉서로 색칠하고 괄호 짝 맞추기와 주석 처리를 하며, 설치된 rust-analyzer로 자동완성, 이동, 호버, 진단, 이름 바꾸기, 인레이 힌트, rustfmt 포맷을 쓴다. (#428)
- Cargo 실행 구성으로 `cargo build`, `cargo run`, `cargo test`를 실행하고, `cargo test` 결과를 테스트 트리에 보여 준다. `fn main`과 테스트 옆 여백 아이콘에서 바로 실행한다. (#428)
- Cargo.toml이나 그것이 있는 폴더를 열 수 있고, Project from Existing Sources의 Import project from external model에 "Rust (Cargo)"가 나온다. (#428)
