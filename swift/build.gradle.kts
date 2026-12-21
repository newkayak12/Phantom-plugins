plugins {
  id("phantom-plugin")
}

version = "0.1.0"

dependencies {
  intellijPlatform {
    // Phantom Language Server Client (LSP4IJ): SourceKit-LSP runs through its language server extension points
    localPlugin(project(":lsp4ij"))
  }
}
