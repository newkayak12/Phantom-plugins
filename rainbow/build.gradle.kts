import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.1.4"

dependencies {
  intellijPlatform {
    // tests only: Java source to highlight (the plugin itself works on any language)
    phantomPlugin(project, "com.intellij.java")
    testFramework(TestFrameworkType.Plugin.Java, providers.gradleProperty("platformTestBuild"))
  }
}
