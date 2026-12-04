plugins {
  id("phantom-plugin")
}

version = "0.6.7"

dependencies {
  intellijPlatform {
    bundledPlugin("org.jetbrains.plugins.yaml")
  }
}
