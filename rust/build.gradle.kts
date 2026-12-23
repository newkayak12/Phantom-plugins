plugins {
  id("phantom-plugin")
}

version = "0.1.0"

dependencies {
  intellijPlatform {
    // Phantom Language Server Client (LSP4IJ): rust-analyzer runs through its language server extension points
    localPlugin(project(":lsp4ij"))
    // The test runner tree (SMTRunnerConsoleProperties) for cargo test, in the platform's intellij.platform.testRunner module
    bundledPlugin("intellij.testRunner.plugin")
    // Optional: Project from Existing Sources (ProjectImportProvider, in the Java plugin's intellij.java.ui module)
    bundledPlugin("com.intellij.java")
  }
}
