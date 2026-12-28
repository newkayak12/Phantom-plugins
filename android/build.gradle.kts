import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.1.6"

dependencies {
  intellijPlatform {
    // Remote JVM Debug (RemoteConfiguration), which attaches the debugger to the app through adb forward
    phantomPlugin(project, "com.intellij.java")
    // Composable call highlighting (android-kotlin.xml). phantom-compat.yml: Phantom publishes Kotlin as a plugin of its
    // own; -PkotlinPlugin=<Kotlin plugin zip or dir> takes it from there
    providers.gradleProperty("kotlinPlugin").orNull?.let { localPlugin(it) } ?: phantomPlugin(project, "org.jetbrains.kotlin")
    testFramework(TestFrameworkType.Plugin.Java, providers.gradleProperty("platformTestBuild"))
  }
}
