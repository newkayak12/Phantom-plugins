plugins {
  id("phantom-plugin")
}

version = "0.3.4"

dependencies {
  intellijPlatform {
    bundledPlugin("org.jetbrains.plugins.yaml")
  }
}
