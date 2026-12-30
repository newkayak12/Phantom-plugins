// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.util.JDOMUtil
import com.intellij.openapi.util.SystemInfo
import com.intellij.util.io.Decompressor
import com.intellij.util.io.HttpRequests
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.HexFormat
import org.jdom.Element

internal object AndroidSdkDownload {
  private const val REPOSITORY = "https://dl.google.com/android/repository/"
  private const val TOOLS = "cmdline-tools;latest"
  private const val LICENSE = "android-sdk-license"
  private const val MANAGER_JAR = "lib/sdkmanager-classpath.jar"

  data class Plan(val archive: String, val sha1: String, val packages: List<String>, val license: String)

  fun load(api: Int, os: String, arch: String, indicator: ProgressIndicator): Plan {
    val xml = HttpRequests.request(REPOSITORY + "repository2-3.xml").readString(indicator)
    return parse(xml, api, os, arch)
  }

  fun parse(xml: String, api: Int, os: String, arch: String): Plan {
    val root = JDOMUtil.load(xml)
    val stable = root.getChildren("remotePackage").filter {
      it.getChild("channelRef")?.getAttributeValue("ref") == "channel-0" &&
        it.getChild("uses-license")?.getAttributeValue("ref") == LICENSE
    }.associateBy { it.getAttributeValue("path") }
    val (file, checksum) = toolsArchive(stable[TOOLS], os, arch)
    val platform = "platforms;android-$api"
    if (platform !in stable || "platform-tools" !in stable) throw IOException(AndroidBundle.message("sdk.install.no.platform", api))
    val buildTools = stable.values.filter { it.getAttributeValue("path").startsWith("build-tools;$api.") }
      .maxWithOrNull(compareBy({ revision(it, "minor") }, { revision(it, "micro") }))
    val packages = listOfNotNull(platform, "platform-tools", buildTools?.getAttributeValue("path"))
    val license = root.getChildren("license").firstOrNull { it.getAttributeValue("id") == LICENSE }?.text?.trim()
      ?.takeUnless(String::isBlank) ?: throw IOException(AndroidBundle.message("sdk.install.no.license"))
    return Plan(file, checksum, packages, license)
  }

  private fun toolsArchive(tools: Element?, os: String, arch: String): Pair<String, String> {
    val archive = tools?.getChild("archives")?.getChildren("archive").orEmpty()
      .filter { it.getChildText("host-os") == os }
      .filter { it.getChildText("host-arch") == null || it.getChildText("host-arch") == arch }
      .maxByOrNull { it.getChildText("host-arch") != null }
      ?.getChild("complete")
    val file = archive?.getChildTextTrim("url").orEmpty()
    val checksum = archive?.getChildTextTrim("checksum").orEmpty()
    if (!file.matches(Regex("""commandlinetools-[\w-]+\.zip""")) || !checksum.matches(Regex("[a-f0-9]{40}"))) {
      throw IOException(AndroidBundle.message("sdk.install.no.tools"))
    }
    return file to checksum
  }

  private fun revision(pkg: Element, part: String): Int = pkg.getChild("revision")?.getChildText(part)?.toIntOrNull() ?: 0

  fun install(sdk: Path, api: Int, plan: Plan, indicator: ProgressIndicator) {
    val tools = sdk.resolve("cmdline-tools/latest")
    val manager = findManager(tools) ?: installTools(sdk, tools, plan, indicator)
    val command = GeneralCommandLine(managerCommand(manager, sdk, plan.packages))
    val process = CapturingProcessHandler(command)
    // The dialog has already displayed the license shared by the selected packages. Only the legacy CLI prompts again.
    runCatching { process.processInput.bufferedWriter().use { if (isLegacy(manager)) it.write("y\n") } }
    val result = process.runProcessWithProgressIndicator(indicator)
    indicator.checkCanceled()
    if (result.exitCode != 0 || !Files.isRegularFile(sdk.resolve("platforms/android-$api/android.jar")) ||
      !Files.isRegularFile(AndroidSdk.adb(sdk))
    ) {
      throw IOException((result.stderr.ifBlank { result.stdout }).takeLast(2_000))
    }
  }

  private fun isLegacy(manager: Path): Boolean = manager.fileName.toString() == "sdkmanager-classpath.jar"

  internal fun findManager(tools: Path): Path? {
    val native = tools.resolve(if (SystemInfo.isWindows) "bin/android.exe" else "bin/android")
    return listOf(native, tools.resolve(MANAGER_JAR)).firstOrNull { Files.isRegularFile(it) }
  }

  internal fun managerCommand(manager: Path, sdk: Path, packages: List<String>): List<String> {
    if (!isLegacy(manager)) {
      return listOf(manager.toString(), "--no-metrics", "--sdk=$sdk", "sdk", "install", "--no-downgrade") + packages
    }
    val java = Path.of(System.getProperty("java.home"), "bin", if (SystemInfo.isWindows) "java.exe" else "java")
    return listOf(
      java.toString(), "-cp", manager.toString(), "com.android.sdklib.tool.sdkmanager.SdkManagerCli", "--sdk_root=$sdk", "--install",
    ) + packages
  }

  private fun installTools(sdk: Path, tools: Path, plan: Plan, indicator: ProgressIndicator): Path {
    Files.createDirectories(sdk)
    val staged = Files.createTempDirectory(sdk, ".phantom-sdk-")
    try {
      val zip = staged.resolve("tools.zip")
      HttpRequests.request(REPOSITORY + plan.archive).saveToFile(zip.toFile(), indicator)
      val digest = MessageDigest.getInstance("SHA-1")
      DigestInputStream(Files.newInputStream(zip), digest).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (input.read(buffer) >= 0) indicator.checkCanceled()
      }
      if (HexFormat.of().formatHex(digest.digest()) != plan.sha1) throw IOException(AndroidBundle.message("sdk.install.bad.archive"))
      Decompressor.Zip(zip).withZipExtensions().removePrefixPath("cmdline-tools")
        .postProcessor { _: Path -> indicator.checkCanceled() }.extract(staged.resolve("tools"))
      val extracted = staged.resolve("tools")
      val manager = embeddedManager(extracted)
      Files.createDirectories(tools.parent)
      Files.move(extracted, tools)
      return tools.resolve(extracted.relativize(manager))
    }
    finally {
      staged.toFile().deleteRecursively()
    }
  }

  private fun embeddedManager(extracted: Path): Path {
    val manager = findManager(extracted) ?: throw IOException(AndroidBundle.message("sdk.install.bad.archive"))
    if (SystemInfo.isWindows || isLegacy(manager) || Files.isExecutable(manager)) return manager
    if (manager.toFile().setExecutable(true)) return manager
    throw IOException(AndroidBundle.message("sdk.install.bad.archive"))
  }
}
