// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.util.SystemInfo
import java.io.StringReader
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/**
 * Finds the user's Android SDK the way the Android Gradle plugin does (local.properties sdk.dir, then ANDROID_HOME and
 * ANDROID_SDK_ROOT), with the path from Settings | Tools | Android first and Android Studio's default folder last.
 */
object AndroidSdk {
  fun resolve(configured: String?, env: (String) -> String?, projectDir: Path?, home: Path?): Path? {
    val candidates = sequence {
      configured?.takeIf { it.isNotBlank() }?.let { yield(it) }
      projectDir?.resolve("local.properties")?.takeIf { Files.isRegularFile(it) }?.let { file ->
        sdkDirFromLocalProperties(Files.readString(file))?.let { yield(it) }
      }
      env("ANDROID_HOME")?.let { yield(it) }
      env("ANDROID_SDK_ROOT")?.let { yield(it) }
      home?.let { yield(defaultPath(it).toString()) }
    }
    return candidates.map { Path.of(it.trim()) }.firstOrNull { Files.isDirectory(it) }
  }

  /** java.util.Properties undoes the escaping Android Studio writes on Windows (C\\:\\Users\\...). */
  fun sdkDirFromLocalProperties(text: String): String? =
    Properties().apply { load(StringReader(text)) }.getProperty("sdk.dir")?.takeIf { it.isNotBlank() }

  fun adb(sdk: Path): Path = sdk.resolve("platform-tools").resolve(executable("adb"))

  fun emulator(sdk: Path): Path = sdk.resolve("emulator").resolve(executable("emulator"))

  fun defaultPath(home: Path): Path = home.resolve(defaultSdkFolder())

  private fun executable(name: String) = if (SystemInfo.isWindows) "$name.exe" else name

  private fun defaultSdkFolder() = when {
    SystemInfo.isMac -> "Library/Android/sdk"
    SystemInfo.isWindows -> "AppData/Local/Android/Sdk"
    else -> "Android/Sdk"
  }
}
