import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.2.2"

dependencies {
  intellijPlatform {
    phantomPlugin(project, "com.intellij.java")
    bundledPlugin("org.jetbrains.plugins.yaml")
    testFramework(TestFrameworkType.Plugin.Java, providers.gradleProperty("platformTestBuild"))
  }
}
