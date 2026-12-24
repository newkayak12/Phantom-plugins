# Support for Rust

`dev.phantom.rust` · [한국어](./KOR.md)

Rust editing, building, running and testing with the toolchain you already have (rustup), through rust-analyzer.
Requires the Phantom Language Server Client plugin (`lsp4ij`).

- **Editing**: `.rs` files are colored by the plugin's own lexer (keywords, strings with escapes, raw strings
  `r#"..."#`, byte and C strings, chars, lifetimes, nested block comments, doc comments, numbers with type suffixes,
  attributes `#[...]`, macro calls `name!`; colors in **Settings | Editor | Color Scheme | Rust**), with brace
  matching and Comment Line/Block. rust-analyzer adds completion, navigation, hover, diagnostics, rename, semantic
  highlighting, inlay hints, code folding and parameter info. Reformat Code asks rust-analyzer, which formats with
  rustfmt (and its `rustfmt.toml`). rust-analyzer starts once a `.rs` file is opened and uses the nearest
  `Cargo.toml` above it; in a folder without a root `Cargo.toml`, the packages up to three levels down are passed to it.
- **Cargo run configuration**: `cargo build`, `cargo run` and `cargo test` in a package directory, optionally with
  `--package`, `--bin` (build and run), a test filter (test) and extra arguments. The editor lists the workspace's
  packages and binaries, read from `cargo metadata --format-version 1 --no-deps` when you open it. `cargo test`
  results show in the test runner tree, one node per test binary, with the captured output and panic message of a
  failed test.
- **Debugging**: Debug on a `cargo run` or `cargo test` configuration, or from a run icon, builds and starts the binary or
  the first test binary with a matching test in lldb-dap, with breakpoints, stepping and readable `String`, `Vec` and other
  std values from the toolchain's own LLDB formatters. macOS has lldb-dap in Xcode or its Command Line Tools; on Linux it
  comes with LLVM and has to be on the PATH. Not on Windows.
- **Run icons**: `fn main` in `src/main.rs`, `src/bin/<name>.rs`, `src/bin/<name>/main.rs` and the
  `path` of a `[[bin]]` table runs `cargo run --bin <name>`; `#[test]` functions (also `#[tokio::test]` and similar) and test modules run
  `cargo test <path>`, such as `net::client::tests::connects`, a single
  test with `--exact`.
- **Tools**: rust-analyzer and cargo are taken from the directory set in **Settings | Languages & Frameworks | Rust**,
  else from `~/.cargo/bin`, else from the PATH. The plugin installs and downloads nothing: without rust-analyzer it
  says to run `rustup component add rust-analyzer`.

Not yet: Rerun Failed Tests, and opening a test's source from the test tree.
