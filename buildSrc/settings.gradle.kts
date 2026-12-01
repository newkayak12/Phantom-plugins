dependencyResolutionManagement {
  repositories {
    // Maven Central's mirror first, as in ../settings.gradle.kts
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    gradlePluginPortal()
    mavenCentral()
  }
}
