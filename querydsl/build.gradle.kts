import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.1.7"

dependencies {
  intellijPlatform {
    phantomPlugin(project, "com.intellij.java")
    testFramework(TestFrameworkType.Plugin.Java, providers.gradleProperty("platformTestBuild"))
    // Kotlin entities in tests; phantom-compat.yml: -PkotlinPlugin=<Kotlin plugin zip or dir> takes Kotlin from Phantom's own plugin
    providers.gradleProperty("kotlinPlugin").orNull?.let { localPlugin(it) } ?: phantomPlugin(project, "org.jetbrains.kotlin")
  }
}
