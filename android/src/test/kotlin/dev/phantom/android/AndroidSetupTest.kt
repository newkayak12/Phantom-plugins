// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.ui.EditorNotificationProvider
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

class AndroidSetupTest : BasePlatformTestCase() {
  private lateinit var dir: Path
  private val noEnv: (String) -> String? = { null }

  override fun setUp() {
    super.setUp()
    dir = Files.createTempDirectory("android-setup")
  }

  override fun tearDown() {
    try {
      dir.toFile().deleteRecursively()
    } finally {
      super.tearDown()
    }
  }

  fun testStepsFollowWhatIsMissing() {
    val app = Files.createDirectories(dir.resolve("app"))
    val sdk = dir.resolve("sdk")
    Files.createDirectories(sdk.resolve("platforms/android-34"))
    Files.writeString(sdk.resolve("platforms/android-34/android.jar"), "")
    assertEquals(AndroidSetupStep.NO_SDK, AndroidSetup.nextStep(null, dir, app, false, noEnv))
    assertEquals(AndroidSetupStep.WRITE_SDK_DIR, AndroidSetup.nextStep(sdk, dir, app, false, noEnv))
    // Gradle finds the SDK through ANDROID_HOME as well, so local.properties is not needed then
    assertEquals(AndroidSetupStep.SYNC_CLASSPATH, AndroidSetup.nextStep(sdk, dir, app, false) { if (it == "ANDROID_HOME") "$sdk" else null })
    AndroidSetup.writeSdkDir(dir, sdk)
    assertTrue(AndroidSetup.hasSdkDir(dir))
    assertEquals(AndroidSetupStep.SYNC_CLASSPATH, AndroidSetup.nextStep(sdk, dir, app, false, noEnv))
    assertEquals(AndroidSetupStep.GENERATE_R, AndroidSetup.nextStep(sdk, dir, app, true, noEnv))
    val rJar = app.resolve("build/intermediates/compile_and_runtime_not_namespaced_r_class_jar/debug/processDebugResources/R.jar")
    Files.createDirectories(rJar.parent)
    Files.writeString(rJar, "")
    assertNull(AndroidSetup.nextStep(sdk, dir, app, true, noEnv))
  }

  fun testDownloadIsOfferedWhenTheSdkDirectoryHasNoPlatform() {
    val sdk = Files.createDirectories(dir.resolve("sdk"))
    assertEquals(AndroidSetupStep.NO_SDK, AndroidSetup.nextStep(sdk, dir, dir, false) { "set" })
  }

  fun testSdkDirIsEscapedAndReplacesTheOldLine() {
    assertEquals("sdk.dir=C\\:\\\\Android\\\\Sdk\n", AndroidSetup.withSdkDir("", Path.of("C:\\Android\\Sdk")))
    assertEquals("C:\\Android\\Sdk", AndroidSdk.sdkDirFromLocalProperties(AndroidSetup.withSdkDir("", Path.of("C:\\Android\\Sdk"))))
    assertEquals("# keep\nkey=v\nsdk.dir=/sdk\n", AndroidSetup.withSdkDir("# keep\nsdk.dir=/old\nkey=v\n", Path.of("/sdk")))
  }

  fun testBannerIsRegistered() {
    assertNotNull(EditorNotificationProvider.EP_NAME.getExtensions(project).firstOrNull { it is AndroidSetupNotificationProvider })
  }
}
