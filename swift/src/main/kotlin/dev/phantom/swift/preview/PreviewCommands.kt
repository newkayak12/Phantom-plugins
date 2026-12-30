// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.preview

import com.google.gson.JsonParser
import com.intellij.execution.configurations.GeneralCommandLine
import dev.phantom.swift.xcode.XcodeBuildServer
import java.io.File

/** What a Swift compile in an xcodebuild log says about a module: enough to compile one of its files again. */
data class SwiftModuleFlags(
  val module: String,
  val target: String?,
  val sdk: String?,
  val searchPaths: List<String>,
  val frameworkPaths: List<String>,
  val files: List<String>,
  val fileList: String?,
)

/** After a save: [build] runs xcodebuild again, [launch] reinstalls and relaunches the host app. Neither: inject only. */
data class PreviewPlan(val build: Boolean, val launch: Boolean)

/**
 * The commands of the simulator preview and the decisions between them. Pure, so the tests check them without Xcode.
 * Everything runs through `xcrun` and `xcodebuild`, which need full Xcode: the Command Line Tools have neither the
 * iOS SDK nor simctl.
 */
object PreviewCommands {
  const val HOST = "PhantomPreviewHost"
  const val HOST_BUNDLE_ID = "dev.phantom.PreviewHost"
  const val AGENT = "PhantomPreviewAgent"

  // iOS 16: UIHostingController and MainActor.assumeIsolated back-deployed; older simulators are rarely installed
  const val MIN_IOS = "16.0"

  fun triple(arch: String): String = "$arch-apple-ios$MIN_IOS-simulator"

  /** True for an Xcode developer directory (`xcode-select -p`), false for the Command Line Tools. */
  fun isFullXcode(developerDir: String): Boolean = developerDir.isNotBlank() && !developerDir.trim().endsWith("CommandLineTools")

  /**
   * Builds [scheme] for simulator [udid] into [derived]. Testability makes internal declarations reachable from the
   * preview library's `@testable import`; the index store is skipped because the IDE does not read it.
   */
  fun xcodebuild(project: PreviewProject, scheme: String, udid: String, derived: String, settings: Boolean = false): GeneralCommandLine {
    val container = project.container?.let { listOf(if (it.endsWith(".xcworkspace")) "-workspace" else "-project", it) }.orEmpty()
    val action = if (settings) listOf("-showBuildSettings", "-json") else listOf("build")
    return GeneralCommandLine(
      listOf("xcodebuild") + container +
        listOf("-scheme", scheme, "-configuration", "Debug", "-destination", "platform=iOS Simulator,id=$udid", "-derivedDataPath", derived) +
        action + listOf("ENABLE_TESTABILITY=YES", "ONLY_ACTIVE_ARCH=YES", "COMPILER_INDEX_STORE_ENABLE=NO"),
    ).withWorkingDirectory(File(project.dir).toPath())
  }

  /** Lists the schemes; xcodebuild opens a package's Package.swift itself when no project is named. */
  fun list(project: PreviewProject): GeneralCommandLine =
    if (project.isPackage) GeneralCommandLine("xcodebuild", "-list", "-json").withWorkingDirectory(File(project.dir).toPath())
    else XcodeBuildServer.listCommand(File(project.dir).toPath(), project.container!!)

  /** The scheme to build: a package's `<name>-Package` scheme (all its targets), else the one named like the project, else the first. */
  fun scheme(schemes: List<String>, project: PreviewProject): String? {
    val preferred = if (project.isPackage) schemes.firstOrNull { it.endsWith("-Package") } ?: schemes.firstOrNull { it == project.target }
    else schemes.firstOrNull { it == project.container!!.substringBeforeLast('.') }
    return preferred ?: schemes.firstOrNull()
  }

  /** The app of an Xcode scheme from `-showBuildSettings -json`: its path and bundle id, or null when no target builds an .app. */
  fun app(settingsJson: String): Pair<String, String>? {
    val targets = runCatching { JsonParser.parseString(settingsJson).asJsonArray }.getOrNull() ?: return null
    return targets.mapNotNull { it.asJsonObject.getAsJsonObject("buildSettings") }
      .filter { it.get("WRAPPER_EXTENSION")?.asString == "app" }
      .firstNotNullOfOrNull { s ->
        val path = s.get("CODESIGNING_FOLDER_PATH")?.asString ?: return@firstNotNullOfOrNull null
        val id = s.get("PRODUCT_BUNDLE_IDENTIFIER")?.asString ?: return@firstNotNullOfOrNull null
        path to id
      }
  }

  /**
   * The Swift compiles of an xcodebuild log. Xcode prints each module's driver command (`builtin-SwiftDriver -- swiftc
   * ...` or `swiftc ...`) with backslash-escaped spaces; its sources are listed inline or in an @…SwiftFileList.
   */
  fun parseDriverCommands(log: String): List<SwiftModuleFlags> = log.lineSequence().mapNotNull { line ->
    if ("-module-name" !in line) return@mapNotNull null
    val words = words(line)
    val start = words.indexOfFirst { it == "swiftc" || it.endsWith("/swiftc") }.takeIf { it >= 0 } ?: return@mapNotNull null
    val args = words.drop(start + 1)
    var module: String? = null
    var target: String? = null
    var sdk: String? = null
    var fileList: String? = null
    val includes = mutableListOf<String>()
    val frameworks = mutableListOf<String>()
    val files = mutableListOf<String>()
    var i = 0
    while (i < args.size) {
      val arg = args[i]
      val next = args.getOrNull(i + 1)
      when {
        arg == "-module-name" -> module = next.also { i++ }
        arg == "-target" -> target = next.also { i++ }
        arg == "-sdk" -> sdk = next.also { i++ }
        arg == "-I" -> next?.let(includes::add).also { i++ }
        arg == "-F" -> next?.let(frameworks::add).also { i++ }
        arg.startsWith("-I") -> includes += arg.removePrefix("-I")
        arg.startsWith("-F") -> frameworks += arg.removePrefix("-F")
        arg.startsWith("@") && arg.endsWith(".SwiftFileList") -> fileList = arg.removePrefix("@")
        arg.startsWith("-") -> if (next != null && !next.startsWith("-") && arg in VALUED) i++
        arg.endsWith(".swift") -> files += arg
      }
      i++
    }
    module?.let { SwiftModuleFlags(it, target, sdk, includes, frameworks, files, fileList) }
  }.distinctBy { it.module }.toList()

  // Driver options followed by a value that could end in .swift
  private val VALUED = setOf("-o", "-output-file-map", "-emit-module-path", "-emit-objc-header-path", "-working-directory", "-Xcc", "-Xfrontend")

  /** Splits a logged command line: backslash escapes the next character, double quotes group. */
  internal fun words(line: String): List<String> {
    val words = mutableListOf<String>()
    val word = StringBuilder()
    var quoted = false
    var any = false
    var i = 0
    while (i < line.length) {
      val c = line[i]
      when {
        c == '\\' && i + 1 < line.length -> word.append(line[++i]).also { any = true }
        c == '"' -> quoted = !quoted.also { any = true }
        c.isWhitespace() && !quoted -> {
          if (any) words += word.toString()
          word.clear()
          any = false
        }
        else -> word.append(c).also { any = true }
      }
      i++
    }
    if (any) words += word.toString()
    return words
  }

  /** The module that compiled [file]: its sources inline, or in its file list read by [readFileList]. */
  fun moduleOf(file: String, modules: List<SwiftModuleFlags>, readFileList: (String) -> List<String> = ::readLines): SwiftModuleFlags? {
    // Xcode can resolve a symlink such as /var before writing the SwiftFileList, while the editor keeps the open path.
    val canonical = canonicalPath(file)
    return modules.firstOrNull { module ->
      val sources = module.files.asSequence() + module.fileList?.let(readFileList).orEmpty().asSequence()
      sources.any { it == file || canonical != null && canonicalPath(it) == canonical }
    }
  }

  private fun canonicalPath(path: String): String? = runCatching { File(path).canonicalPath }.getOrNull()

  private fun readLines(path: String): List<String> = File(path).takeIf { it.isFile }?.readLines()?.map { it.trim() }.orEmpty()

  /**
   * Compiles the preview source of [module] into [output]. Symbols of the module and of the frameworks it links come
   * from the running app (dynamic lookup), or for a package, which has no app, from its built [objects].
   */
  fun dylib(module: SwiftModuleFlags, arch: String, products: String, source: String, output: String, objects: List<String>): GeneralCommandLine {
    val args = mutableListOf("xcrun", "--sdk", "iphonesimulator", "swiftc", "-emit-library", "-parse-as-library", "-Onone", "-g")
    args += listOf("-module-name", File(output).nameWithoutExtension + "_" + PreviewSource.moduleName(module.module))
    args += listOf("-target", module.target ?: triple(arch))
    module.sdk?.let { args += listOf("-sdk", it) }
    (listOf(products) + module.searchPaths).distinct().forEach { args += listOf("-I", it) }
    (listOf(products) + module.frameworkPaths).distinct().forEach { args += listOf("-F", it) }
    args += listOf("-Xlinker", "-undefined", "-Xlinker", "dynamic_lookup")
    args += objects
    args += listOf(source, "-o", output)
    return GeneralCommandLine(args)
  }

  /** The agent library, from its Swift source and the C file whose constructor starts it when dyld loads it. */
  fun agent(arch: String, swift: String, c: String, dir: String): List<GeneralCommandLine> = listOf(
    GeneralCommandLine("xcrun", "--sdk", "iphonesimulator", "clang", "-c", "-target", triple(arch), c, "-o", "$dir/init.o"),
    GeneralCommandLine(
      "xcrun", "--sdk", "iphonesimulator", "swiftc", "-emit-library", "-parse-as-library", "-module-name", AGENT,
      "-target", triple(arch), swift, "$dir/init.o", "-o", "$dir/$AGENT.dylib",
    ),
  )

  /** The empty app that hosts previews of a package. */
  fun host(arch: String, main: String, app: String): GeneralCommandLine =
    GeneralCommandLine("xcrun", "--sdk", "iphonesimulator", "swiftc", "-target", triple(arch), main, "-o", "$app/$HOST")

  fun hostInfoPlist(): String = """
    |<?xml version="1.0" encoding="UTF-8"?>
    |<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
    |<plist version="1.0"><dict>
    |  <key>CFBundleIdentifier</key><string>$HOST_BUNDLE_ID</string>
    |  <key>CFBundleExecutable</key><string>$HOST</string>
    |  <key>CFBundleName</key><string>Preview</string>
    |  <key>CFBundlePackageType</key><string>APPL</string>
    |  <key>CFBundleShortVersionString</key><string>1.0</string>
    |  <key>CFBundleVersion</key><string>1</string>
    |  <key>CFBundleSupportedPlatforms</key><array><string>iPhoneSimulator</string></array>
    |  <key>MinimumOSVersion</key><string>$MIN_IOS</string>
    |  <key>UIDeviceFamily</key><array><integer>1</integer><integer>2</integer></array>
    |  <key>UIApplicationSceneManifest</key><dict>
    |    <key>UIApplicationSupportsMultipleScenes</key><false/>
    |    <key>UISceneConfigurations</key><dict>
    |      <key>UIWindowSceneSessionRoleApplication</key><array><dict>
    |        <key>UISceneDelegateClassName</key><string>PhantomPreviewSceneDelegate</string>
    |      </dict></array>
    |    </dict>
    |  </dict>
    |  <key>UILaunchScreen</key><dict/>
    |</dict></plist>
    |""".trimMargin()

  /** Boots [udid] if needed and waits until it is ready. */
  fun boot(udid: String) = GeneralCommandLine("xcrun", "simctl", "bootstatus", udid, "-b")

  fun install(udid: String, app: String) = GeneralCommandLine("xcrun", "simctl", "install", udid, app)

  /** Launches the app with the agent inserted; simctl passes SIMCTL_CHILD_ variables to the app without the prefix. */
  fun launch(udid: String, bundleId: String, agent: String, dir: String): GeneralCommandLine =
    GeneralCommandLine("xcrun", "simctl", "launch", "--terminate-running-process", udid, bundleId)
      .withEnvironment(mapOf("SIMCTL_CHILD_DYLD_INSERT_LIBRARIES" to agent, "SIMCTL_CHILD_PHANTOM_PREVIEW_DIR" to dir))

  fun screenshot(udid: String, file: String, primaryDisplay: Boolean = true): GeneralCommandLine =
    GeneralCommandLine("xcrun", "simctl", "io", udid, "screenshot", "--type=png").apply {
      if (primaryDisplay) addParameter("--display=primary")
      addParameter(file)
    }

  /** A line of the agent's command file: a sequence number, then tab-separated words, so paths may hold spaces. */
  fun command(seq: Int, vararg words: String): String = (listOf(seq.toString()) + words).joinToString("\t")

  /** The agent's answer to command [seq]: null until it answers, then success or a failure carrying its message. */
  fun status(text: String, seq: Int): Result<Unit>? {
    val parts = text.trim().split('\t')
    if (parts.firstOrNull() != seq.toString()) return null
    return if (parts.getOrNull(1) == "ok") Result.success(Unit) else Result.failure(IllegalStateException(parts.drop(2).joinToString(" ")))
  }

  /**
   * What a save needs. The previewed file alone is compiled again and injected. Another saved Swift file is compiled
   * into the host app (or a package's objects) by xcodebuild; an app then has to be relaunched, while a package's
   * objects are linked into the next preview library. A host not running, or a failed injection (a changed type
   * layout the app's other code still uses, a crash), starts over with a build and a launch.
   */
  fun plan(running: Boolean, saved: Collection<String>, previewFile: String, isPackage: Boolean, injectFailed: Boolean): PreviewPlan = when {
    !running || injectFailed -> PreviewPlan(build = true, launch = true)
    saved.any { it != previewFile } -> PreviewPlan(build = true, launch = !isPackage)
    else -> PreviewPlan(build = false, launch = false)
  }
}
