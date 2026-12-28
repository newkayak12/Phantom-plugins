import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.2.5"

// Whether the IDE the plugin builds against still bundles the Kotlin plugin (IntelliJ Community from the repository does)
val kotlinBundled = providers.gradleProperty("platformFromRepository").isPresent ||
  project.name in providers.gradleProperty("platformFromRepositoryFor").orNull.orEmpty().split(',').map { it.trim() } ||
  file("${providers.gradleProperty("phantomIde").get()}/Contents/plugins/Kotlin").isDirectory

// Uses @Internal indexing API, so an installed zip must not load on another Phantom build than the one it is tested against
intellijPlatform {
  pluginConfiguration {
    ideaVersion {
      sinceBuild = "262.261116"
      untilBuild = "262.*"
    }
  }
}

dependencies {
  intellijPlatform {
    // CodeSmellDetector, the file analysis of the agent index queries
    bundledModule("intellij.platform.vcs.impl")
    phantomPlugin(project, "com.intellij.java", test = true)
    if (kotlinBundled) phantomPlugin(project, "org.jetbrains.kotlin", test = true)
    testFramework(TestFrameworkType.Plugin.Java, providers.gradleProperty("platformTestBuild"))
  }
}

tasks.named<Test>("test") {
  // Stubs reuse is off by default (registry key phantom.localsharedindex.stubs); the tests cover it switched on.
  systemProperty("phantom.localsharedindex.stubs", "true")
  if (!kotlinBundled) {
    filter {
      excludeTestsMatching("dev.phantom.localsharedindex.LocalSharedIndexAllowlistKotlinTest")
      excludeTestsMatching("dev.phantom.localsharedindex.LocalSharedIndexStubsKotlinTest")
      excludeTestsMatching("dev.phantom.localsharedindex.LocalSharedIndexKotlinTest")
      excludeTestsMatching("dev.phantom.localsharedindex.LocalSharedIndexAliasKotlinTest")
    }
  }
}
