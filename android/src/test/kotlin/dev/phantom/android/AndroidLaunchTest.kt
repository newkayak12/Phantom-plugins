// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.testFramework.UsefulTestCase
import java.nio.file.Files

class AndroidLaunchTest : UsefulTestCase() {
  /** Shortened from a merged manifest written by AGP 8.7 for a new "Empty Views Activity" project. */
  private val manifest = """
    <?xml version="1.0" encoding="utf-8"?>
    <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.notes"
        android:versionCode="1" android:versionName="1.0">
      <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35"/>
      <application android:label="Notes">
        <activity android:name="com.example.notes.SettingsActivity" android:exported="false"/>
        <activity android:name=".MainActivity" android:exported="true">
          <intent-filter>
            <action android:name="android.intent.action.MAIN"/>
            <category android:name="android.intent.category.LAUNCHER"/>
          </intent-filter>
        </activity>
        <provider android:name="androidx.startup.InitializationProvider" android:authorities="com.example.notes.startup"/>
      </application>
    </manifest>
  """.trimIndent()

  fun testInstallTaskPerVariant() {
    assertEquals(":app:installDebug", AndroidLaunch.installTask(":app", "debug"))
    assertEquals(":feature:home:installFreeDebug", AndroidLaunch.installTask("feature:home", "freeDebug"))
  }

  fun testLauncherActivityFromMergedManifest() {
    val target = AndroidLaunch.launchTarget(manifest)!!
    assertEquals(LaunchTarget("com.example.notes", "com.example.notes.MainActivity"), target)
    assertEquals("com.example.notes/com.example.notes.MainActivity", target.component)
  }

  fun testActivityAliasCountsAndLibraryManifestHasNoLauncher() {
    val alias = manifest.replace("<activity android:name=\".MainActivity\"", "<activity-alias android:name=\"com.example.Launcher\"")
      .replace("</intent-filter>\n    </activity>", "</intent-filter>\n    </activity-alias>")
    assertEquals("com.example.Launcher", AndroidLaunch.launchTarget(alias)?.activity)
    val library = manifest.replace("android.intent.category.LAUNCHER", "android.intent.category.DEFAULT")
    assertNull(AndroidLaunch.launchTarget(library))
  }

  fun testMergedManifestOfAgp8AndOlder() {
    val dir = Files.createTempDirectory("android-module")
    try {
      val module = AndroidLaunch.moduleDir(dir, ":app")
      assertEquals(dir.resolve("app"), module)
      assertNull(AndroidLaunch.mergedManifest(module, "debug"))
      val old = Files.createDirectories(module.resolve("build/intermediates/merged_manifests/debug")).resolve("AndroidManifest.xml")
      Files.writeString(old, manifest)
      assertEquals(old, AndroidLaunch.mergedManifest(module, "debug"))
      val agp8 = Files.createDirectories(old.parent.resolve("processDebugManifest")).resolve("AndroidManifest.xml")
      Files.writeString(agp8, manifest)
      assertEquals(agp8, AndroidLaunch.mergedManifest(module, "debug"))
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  fun testAmStartWaitsForDebuggerOnlyWhenDebugging() {
    val target = LaunchTarget("com.example.notes", "com.example.notes.MainActivity")
    val run = AndroidLaunch.amStartArgs("emulator-5554", target, debug = false)
    assertEquals(
      listOf(
        "-s", "emulator-5554", "shell", "am", "start", "-n", "com.example.notes/com.example.notes.MainActivity",
        "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER",
      ),
      run,
    )
    assertEquals(run + "-D", AndroidLaunch.amStartArgs("emulator-5554", target, debug = true))
  }

  fun testForwardedPortAndDeviceChoice() {
    assertEquals(listOf("-s", "R58M12345AB", "forward", "tcp:0", "jdwp:4321"), AndroidLaunch.forwardArgs("R58M12345AB", 4321))
    assertEquals(38415, AndroidLaunch.forwardedPort("38415\n"))
    assertNull(AndroidLaunch.forwardedPort("error: no devices/emulators found\n"))
    val emulator = AdbDevice("emulator-5554", "device", null)
    val phone = AdbDevice("R58M12345AB", "device", null)
    val offline = AdbDevice("192.168.0.7:37425", "offline", null)
    assertEquals(emulator, AndroidLaunch.chooseDevice(listOf(emulator, offline), null))
    assertNull(AndroidLaunch.chooseDevice(listOf(emulator, phone), ""))
    assertEquals(phone, AndroidLaunch.chooseDevice(listOf(emulator, phone), "R58M12345AB"))
    assertNull(AndroidLaunch.chooseDevice(listOf(offline), "192.168.0.7:37425"))
  }
}
