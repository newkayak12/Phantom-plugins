// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.1.0"

// LSP4IJ's notebook support compiles against the Notebook Files plugin, which Phantom does not have. Only its interface
// is compiled, from notebook/; NotebookSupport finds no provider and keeps notebooks off.
sourceSets {
  main { java.srcDir("notebook/src/main/java").exclude("com/redhat/devtools/lsp4ij/internal/notebook/impl/**") }
}

dependencies {
  intellijPlatform {
    bundledPlugin("org.jetbrains.plugins.textmate")
    bundledPlugin("com.intellij.properties")
    bundledPlugin("org.jetbrains.plugins.terminal")
    bundledPlugin("com.intellij.modules.json")
    bundledPlugin("intellij.structureView.plugin")
    bundledModule("intellij.spellchecker")
    bundledModule("intellij.platform.debugger")
    bundledModule("intellij.platform.debugger.impl")
    bundledModule("intellij.platform.debugger.impl.shared")
    bundledModule("intellij.platform.debugger.impl.ui")
    testFramework(TestFrameworkType.Platform, providers.gradleProperty("platformTestBuild"))
  }

  // As upstream: LSP4J without its own Gson, which the platform provides
  implementation("org.eclipse.lsp4j:org.eclipse.lsp4j:1.0.0") { exclude(group = "org.eclipse.lsp4j", module = "org.eclipse.lsp4j.jsonrpc") }
  implementation("org.eclipse.lsp4j:org.eclipse.lsp4j.jsonrpc:1.0.0") { exclude(group = "com.google.code.gson", module = "gson") }
  implementation("org.eclipse.lsp4j:org.eclipse.lsp4j.debug:1.0.0") {
    exclude(group = "org.eclipse.lsp4j", module = "org.eclipse.lsp4j.jsonrpc.debug")
  }
  implementation("org.eclipse.lsp4j:org.eclipse.lsp4j.jsonrpc.debug:1.0.0") { exclude(group = "com.google.code.gson", module = "gson") }
  implementation("com.vladsch.flexmark:flexmark:0.64.8")
  implementation("com.vladsch.flexmark:flexmark-ext-tables:0.64.8")
  implementation("com.vladsch.flexmark:flexmark-ext-autolink:0.64.8")
  implementation("com.vladsch.flexmark:flexmark-ext-gfm-strikethrough:0.64.8")

  testImplementation("junit:junit:4.13.2")
  testImplementation(platform("org.junit:junit-bom:6.0.3"))
  testImplementation("org.junit.jupiter:junit-jupiter-api")
  testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")
  testRuntimeOnly("org.junit.vintage:junit-vintage-engine")
  testImplementation("org.junit.platform:junit-platform-launcher")
}

// As upstream's build: its tests expect these settings. Upstream's test fork interceptor (TestForkSandbox, registered in
// the test resources) gives each forked JVM its own IDE directories.
tasks.withType<Test>().configureEach {
  useJUnitPlatform()
  systemProperty("idea.log.leaked.projects.in.tests", "false")
  // IntelliJ's IDE discovery file write on project close can outlive a test and trip its thread leak check
  systemProperty("jetbrains.ide.builtin.descovery.enabled", "false")
  maxParallelForks = 4
  systemProperty("lsp4ij.test.forks", 4)
  systemProperty("junit.platform.launcher.interceptors.enabled", "true")
  // Not run, as upstream's own test task leaves them out: they need IntelliJ's JavaScript plugin or the Notebook Files
  // plugin, which Phantom has neither of. BundledTemplateDocsLinkTest checks pages under upstream's docs/, not copied.
  exclude("**/*JavaScriptPluginTest.class", "**/*NotebookPluginTest.class", "**/BundledTemplateDocsLinkTest.class")
}
