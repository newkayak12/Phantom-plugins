import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.8.11"

dependencies {
  intellijPlatform {
    phantomPlugin(project, "com.intellij.java")
    testFramework(TestFrameworkType.Plugin.Java, providers.gradleProperty("platformTestBuild"))
    bundledPlugin("com.intellij.properties")
    bundledPlugin("org.jetbrains.plugins.yaml")
  }
}
