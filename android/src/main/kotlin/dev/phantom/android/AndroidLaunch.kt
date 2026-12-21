// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/** The package and launcher activity of a merged manifest; the activity name is fully qualified. */
data class LaunchTarget(val packageName: String, val activity: String) {
  val component: String get() = "$packageName/$activity"
}

/** How a run of the Android configuration is put together, kept free of the IDE so it is tested directly. */
object AndroidLaunch {
  private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

  /** ":app" and "freeDebug" give ":app:installFreeDebug", the task the Android Gradle plugin registers per variant. */
  fun installTask(modulePath: String, variant: String): String {
    val module = modulePath.trim().trimEnd(':').let { if (it.startsWith(":")) it else ":$it" }
    return "$module:install${capitalized(variant.trim())}"
  }

  /** ":app" lives in "app", ":feature:home" in "feature/home" (the Gradle default when settings do not move it). */
  fun moduleDir(projectDir: Path, modulePath: String): Path =
    modulePath.split(':').filter { it.isNotBlank() }.fold(projectDir) { dir, part -> dir.resolve(part) }

  /**
   * Where the Android Gradle plugin writes the merged manifest of a variant: AGP 8 puts it under
   * process<Variant>Manifest, AGP 4 to 7 directly under the variant folder.
   */
  fun mergedManifest(moduleDir: Path, variant: String): Path? {
    val merged = moduleDir.resolve("build/intermediates/merged_manifests").resolve(variant)
    val task = "process${capitalized(variant)}Manifest"
    return listOf(merged.resolve(task).resolve("AndroidManifest.xml"), merged.resolve("AndroidManifest.xml"))
      .firstOrNull(Files::isRegularFile)
  }

  /** The first activity or activity-alias with a MAIN action and LAUNCHER category, as the home screen launcher picks. */
  fun launchTarget(manifestXml: String): LaunchTarget? {
    val factory = DocumentBuilderFactory.newInstance().apply {
      isNamespaceAware = true
      setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
    }
    val root = factory.newDocumentBuilder().parse(ByteArrayInputStream(manifestXml.toByteArray())).documentElement
    val packageName = root.getAttribute("package").takeIf { it.isNotEmpty() } ?: return null
    val application = root.children("application").firstOrNull() ?: return null
    val launcher = application.children("activity", "activity-alias").firstOrNull { activity ->
      activity.children("intent-filter").any { filter ->
        filter.children("action").any { it.getAttributeNS(ANDROID_NS, "name") == "android.intent.action.MAIN" } &&
          filter.children("category").any { it.getAttributeNS(ANDROID_NS, "name") == "android.intent.category.LAUNCHER" }
      }
    } ?: return null
    val name = launcher.getAttributeNS(ANDROID_NS, "name")
    return LaunchTarget(packageName, if (name.startsWith(".")) packageName + name else name)
  }

  /** -D makes the app wait for a debugger before it runs any code, so breakpoints in onCreate are hit. */
  fun amStartArgs(serial: String, target: LaunchTarget, debug: Boolean): List<String> =
    listOf(
      "-s", serial, "shell", "am", "start", "-n", target.component, "-a", "android.intent.action.MAIN",
      "-c", "android.intent.category.LAUNCHER",
    ) + if (debug) listOf("-D") else emptyList()

  /** `adb forward tcp:0 jdwp:<pid>` prints the local port it picked. */
  fun forwardedPort(output: String): Int? = output.trim().lineSequence().lastOrNull()?.trim()?.toIntOrNull()

  /** A free local port (tcp:0) forwarded to the app's JDWP endpoint, which only exists while the process is debuggable. */
  fun forwardArgs(serial: String, pid: Int): List<String> = listOf("-s", serial, "forward", "tcp:0", "jdwp:$pid")

  /** The configured serial, else the only device that is online; null when none or several fit. */
  fun chooseDevice(devices: List<AdbDevice>, serial: String?): AdbDevice? {
    val online = devices.filter { it.state == "device" }
    return if (serial.isNullOrBlank()) online.singleOrNull() else online.firstOrNull { it.serial == serial.trim() }
  }

  private fun capitalized(text: String) = text.replaceFirstChar(Char::uppercaseChar)

  private fun Element.children(vararg names: String): List<Element> {
    val nodes = childNodes
    return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.filter { it.tagName in names }
  }
}
