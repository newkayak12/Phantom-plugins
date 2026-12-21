plugins {
  id("phantom-plugin")
}

version = "0.1.1"

dependencies {
  intellijPlatform {
    // Remote JVM Debug (RemoteConfiguration), which attaches the debugger to the app through adb forward
    bundledPlugin("com.intellij.java")
  }
}
