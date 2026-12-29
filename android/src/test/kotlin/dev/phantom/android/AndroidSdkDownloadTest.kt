// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.testFramework.UsefulTestCase
import java.io.IOException

class AndroidSdkDownloadTest : UsefulTestCase() {
  private val hash = "0".repeat(40)

  private fun archive(os: String, arch: String, name: String) = """
    <archive>
      <host-os>$os</host-os><host-arch>$arch</host-arch>
      <complete><url>$name</url><checksum>$hash</checksum></complete>
    </archive>
  """.trimIndent()

  private fun pkg(path: String, body: String = "", license: String = "android-sdk-license") = """
    <remotePackage path="$path"><channelRef ref="channel-0"/><uses-license ref="$license"/>$body</remotePackage>
  """.trimIndent()

  fun testSelectsTheRequestedApiAndHostArchitecture() {
    val arm = archive("macosx", "aarch64", "commandlinetools-mac_arm64-test.zip")
    val x64 = archive("macosx", "x64", "commandlinetools-mac_x86_64-test.zip")
    val repo = """
      <repository>
        <license id="android-sdk-license">Review these terms.</license>
        ${pkg("cmdline-tools;latest", "<archives>$x64$arm</archives>")}
        ${pkg("platforms;android-34")}
        ${pkg("platforms;android-35")}
        ${pkg("platform-tools")}
        ${pkg("build-tools;35.0.2", "<revision><micro>2</micro></revision>")}
        ${pkg("build-tools;35.0.1", "<revision><micro>1</micro></revision>")}
        ${pkg("build-tools;35.0.3", license = "preview-license")}
      </repository>
    """.trimIndent()
    val plan = AndroidSdkDownload.parse(repo, 35, "macosx", "aarch64")
    assertEquals("commandlinetools-mac_arm64-test.zip", plan.archive)
    assertEquals(listOf("platforms;android-35", "platform-tools", "build-tools;35.0.2"), plan.packages)
    assertEquals("Review these terms.", plan.license)
    assertThrows(IOException::class.java) { AndroidSdkDownload.parse(repo, 35, "windows", "x64") }
    assertThrows(IOException::class.java) { AndroidSdkDownload.parse(repo, 36, "macosx", "aarch64") }
  }
}
