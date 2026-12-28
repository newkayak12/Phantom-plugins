import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.7.9"

dependencies {
  intellijPlatform {
    phantomPlugin(project, "com.intellij.java")
    bundledPlugin("com.intellij.modules.json")
    testFramework(TestFrameworkType.Plugin.Java, providers.gradleProperty("platformTestBuild"))
    // phantom-compat.yml: Phantom publishes Kotlin as a plugin of its own; -PkotlinPlugin=<Kotlin plugin zip or dir> takes it from there
    providers.gradleProperty("kotlinPlugin").orNull?.let { localPlugin(it) } ?: phantomPlugin(project, "org.jetbrains.kotlin")
  }
}
