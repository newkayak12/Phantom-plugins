import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.1.2"

dependencies {
  intellijPlatform {
    testFramework(TestFrameworkType.Platform, providers.gradleProperty("platformTestBuild"))
    // LineStatusTrackerManager, for the VCS change marks
    bundledModule("intellij.platform.vcs.impl")
  }
}
