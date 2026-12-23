plugins {
  id("phantom-plugin")
}

version = "0.1.7"

dependencies {
  intellijPlatform {
    // Phantom Language Server Client (LSP4IJ): SourceKit-LSP runs through its language server extension points
    localPlugin(project(":lsp4ij"))
    // The test runner tree (SMTRunnerConsoleProperties) for swift test, in the platform's intellij.platform.testRunner module
    bundledPlugin("intellij.testRunner.plugin")
    // Optional: XcodeGen project.yml schema (JsonSchemaProviderFactory, in the JSON plugin's intellij.json.backend module)
    bundledPlugin("com.intellij.modules.json")
    bundledModule("intellij.json.backend")
    // tests only: YAML files and the inspection that checks them against their JSON schema
    bundledPlugin("org.jetbrains.plugins.yaml")
    bundledModule("intellij.yaml.backend")
  }
}
