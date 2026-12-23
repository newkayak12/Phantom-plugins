plugins {
  id("phantom-plugin")
}

version = "0.1.6"

dependencies {
  intellijPlatform {
    // Phantom Language Server Client (LSP4IJ): SourceKit-LSP runs through its language server extension points
    localPlugin(project(":lsp4ij"))
    // The test runner tree (SMTRunnerConsoleProperties) for swift test, in the platform's intellij.platform.testRunner module
    bundledPlugin("intellij.testRunner.plugin")
  }
}
