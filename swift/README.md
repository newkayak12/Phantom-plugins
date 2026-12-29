# Support for Swift

`dev.phantom.swift` · [한국어](./KOR.md)

Swift editing, building, running and testing with the toolchain you already have (Xcode or swift.org), as VS Code's
Swift extension does. Requires the Phantom Language Server Client plugin (`lsp4ij`).

- **Editing**: `.swift` files are colored by the plugin's own lexer (keywords, strings with interpolation, raw and
  multi-line strings, nested comments, numbers, attributes, `#` directives; colors in **Settings | Editor | Color Scheme |
  Swift**), with brace matching and Comment Line/Block. SourceKit-LSP adds completion, navigation, hover, diagnostics,
  rename, semantic highlighting, code folding, the Structure view and breadcrumbs, inlay hints, parameter info and Call
  Hierarchy. Reformat Code asks SourceKit-LSP, which formats with the toolchain's swift-format (and its
  `.swift-format` file). **New | Swift File** creates an empty Swift file, a SwiftUI view or an `XCTestCase`. It starts once a Swift file is opened, also in a folder holding several
  projects: sourcekit-lsp uses the nearest `Package.swift` (or `compile_commands.json`) above each file.
- **Xcode projects without Package.swift**: sourcekit-lsp needs the compiler commands there. A `.swift` file in such a
  folder shows **Set Up Code Insight**, which builds the scheme you pick (from `xcodebuild -list`, so Xcode is needed)
  once with `xcodebuild build` into its own DerivedData folder in the IDE system directory, writes
  `compile_commands.json` next to the project from the build log and restarts SourceKit-LSP. Nothing extra is
  installed. After project.pbxproj changes (files added, build settings), the banner offers **Refresh Code Insight**.
  A folder that already has `buildServer.json` (xcode-build-server) or `compile_commands.json` gets no banner.
- **SwiftPM run configuration**: `swift build` (optionally `--product`), `swift run <product>` and `swift test`
  (optionally `--filter`) in a package directory, with extra arguments. `swift test` results (XCTest and swift-testing)
  show in the test runner tree. The editor lists the package's executable
  products, read from `swift package describe --type json` when you open it.
- **Debugging**: Debug on a SwiftPM run configuration with the `run` command builds the product and starts it under
  the toolchain's `lldb-dap` (LLDB's debug adapter), with breakpoints set in `.swift` files.
- **iOS Simulator** (macOS with Xcode): the *iOS Simulator* tool window (shown when the project or a subfolder up to three levels down has `Package.swift`, an `.xcodeproj` or an `.xcworkspace`) lists the simulators with Boot and Shut Down.
  The *iOS Simulator* run configuration builds a scheme with `xcodebuild` for the chosen simulator, installs the app
  with `simctl install` and launches it with `simctl launch --console-pty`, so its output shows in the run console.
  Run and Debug open the selected device in Device Hub on Xcode 27 or Simulator.app on earlier versions, using the
  active Xcode installation.
  Its editor detects an unambiguous project or workspace up to three levels down and lists the schemes from
  `xcodebuild -list`. Shared scheme files identify app schemes, which appear first. If exactly one is identified,
  the editor preselects it in an empty configuration. You can also type a scheme name.
  *Build only* stops after the build and works with library schemes. Compiler errors, warnings and notes in the
  build output link to the file, line and column.
  *Run tests* runs `xcodebuild test` instead (optionally `-only-testing` for some targets, classes or methods) and
  shows the XCTest and swift-testing results in the test runner tree; failure locations link to the file and line.
  Debug on it builds and installs the same way, launches the app with `simctl launch --wait-for-debugger` and attaches
  the toolchain's `lldb-dap` to its process, so breakpoints in `.swift` files stop in the simulator app; the app's
  output shows in the debug console.
- **iOS devices** (Xcode 15 or later; Debug needs Xcode 16): paired iOS devices from `xcrun devicectl list devices`
  appear in the run configuration's destination list after the simulators and in a read-only *Devices* section of the
  *iOS Simulator* tool window. On a device the app is built with `xcodebuild -destination id=<UDID>
  -allowProvisioningUpdates` using the signing set up in Xcode (Phantom never changes it; a signing failure says to
  open *Signing & Capabilities* in Xcode), installed with `devicectl device install app` and launched with
  `devicectl device process launch --console`, so its output shows in the run console. Debug launches it with
  `--start-stopped` and attaches `lldb-dap` with LLDB's `device select` and `device process attach`; the app's
  output does not show while debugging.
- **Running tests from the editor**: `XCTestCase` subclasses, their `test...` methods and swift-testing `@Test`
  functions get a run icon in the gutter. In a package it runs `swift test --filter`; in an Xcode project
  `xcodebuild test -only-testing:<target>/<class>/<method>`, taking the file's folder as the test target and the scheme
  and simulator from an existing *iOS Simulator* configuration (else the project name as scheme). *Rerun Failed Tests*
  in the test tree runs only the failed tests (in Xcode projects: XCTest ones).
- **Running executables from the editor**: `@main` and the first line of a `main.swift` in `Sources/<target>` of a
  package get a run icon that runs `swift run <target>` (the product is taken to have the target's name).
- **Xcode project files**: the `Contents.json` of an asset catalog `.imageset`, `.colorset` or `.appiconset` opens
  with a *Preview* tab showing its images (by idiom, size, scale and appearance) and color swatches; the text stays in
  the second tab. `.plist` and `.entitlements` files open as XML, with Quick Documentation for common Info.plist and
  entitlement keys. XcodeGen's `project.yml` (with top-level `targets` or `include`) gets completion and validation
  of its top-level and target keys from a schema written for Phantom (needs the JSON and YAML plugins).
- **SwiftUI Preview** (macOS, full Xcode): `#Preview { ... }` blocks and `PreviewProvider` types get a *Show
  Preview* icon in the gutter, which opens the *SwiftUI Preview* tool window on that preview. It lists the previews of
  the Swift file in the editor and the iOS simulators; the chosen preview runs live in the chosen simulator, and the
  tool window shows its screen, about five frames a second. A click activates the control under it, a drag or the
  scroll wheel scrolls. Works in a Swift package (files under `Sources/<target>`) and in an Xcode project or
  workspace (the scheme named like the project, else the first). How it works: the scheme is built once with
  `xcodebuild` for the simulator, into `.build/phantom-preview` next to the package or project, and the host app is
  launched with a small Phantom agent library inserted (`DYLD_INSERT_LIBRARIES`): the project's own app, or for a
  package an empty app. The previewed file is then compiled alone into a library, which `@testable import`s its
  module, and the agent loads it and shows the preview, as InjectionIII does. Saving the file compiles and injects it
  again in about a second; picking another preview of the file needs no compile. Saving another Swift file rebuilds
  with `xcodebuild` (an app is relaunched). When the injected library does not load, or the app stops answering
  (for example after a type's stored properties changed), the preview rebuilds and relaunches once. *Rebuild and
  Relaunch* starts over; *Update on Save* (on by default) can be turned off. Compiler errors show in the tool window
  against your file. Limits: simulator only; clicks use accessibility activation rather than real touches (public
  tools cannot send touches to a simulator), so gestures, long presses and text input do not reach the app; the
  screen is a sequence of `simctl io screenshot` frames, not a video stream; `@Previewable` state starts with its
  initial value. With only the Command Line Tools selected, the tool window says that full Xcode is needed.
- **Toolchain**: `sourcekit-lsp`, `swift` and `lldb-dap` come from the directory set in **Settings | Languages & Frameworks | Swift**,
  else from `xcrun --find` on macOS, else from the PATH.

The plugin has no startup activity and makes no network requests; the tools run only when you open a Swift file,
edit or start a run configuration, or show a SwiftUI preview.
