// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.preview

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.execution.process.ProcessOutput
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.util.SystemInfo
import com.intellij.util.system.CpuArch
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.xcode.XcodeBuildServer
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO

/** A preview running in the simulator, or the reason there is none (compiler errors included). */
sealed interface PreviewResult {
  data object Live : PreviewResult

  class Failure(val message: String) : PreviewResult
}

/**
 * Runs SwiftUI previews in an iOS Simulator. The first preview builds the scheme with xcodebuild, installs the host
 * app (the project's own app, or for a package an empty app) and launches it with Phantom's agent inserted. Every
 * preview after that compiles only the previewed file into a library and has the agent load it ([PreviewSource]);
 * switching between the file's previews only calls another function of the loaded library. Blocking, one call at a
 * time, never on the EDT; [cancel] stops the build or compile in progress when a newer save makes it stale.
 */
class SwiftPreviewSession {
  /** A built and running host: [key] is the project and simulator it was built for. */
  private class Host(val key: String, val project: PreviewProject, val udid: String, val dir: File, val modules: List<SwiftModuleFlags>, val products: String)

  data class Request(
    val project: PreviewProject,
    val file: String,
    val text: String,
    val previews: List<SwiftPreview>,
    val index: Int,
    val udid: String,
    val saved: Set<String>,
  )

  private class Failed(message: String, cause: Throwable? = null) : Exception(message, cause)

  private class InjectFailed(message: String) : Exception(message)

  @Volatile private var host: Host? = null

  @Volatile private var running: CapturingProcessHandler? = null

  @Volatile private var cancelled = false
  private var seq = 0
  private var generation = 0
  private val arch = if (CpuArch.isArm64()) "arm64" else "x86_64"

  val isLive: Boolean get() = host != null

  fun cancel() {
    cancelled = true
    running?.destroyProcess()
  }

  /** Forgets the running host, so the next preview builds and launches again. */
  fun reset() {
    host = null
  }

  fun preview(request: Request): PreviewResult {
    cancelled = false
    return try {
      preview(request, injectFailed = false)
    } catch (e: Failed) {
      PreviewResult.Failure(e.message.orEmpty())
    }
  }

  private fun preview(request: Request, injectFailed: Boolean): PreviewResult {
    if (!SystemInfo.isMac) throw Failed(SwiftBundle.message("preview.error.mac"))
    xcodeProblem()?.let { throw Failed(it) }
    val key = request.project.dir + "|" + request.udid
    val current = host?.takeIf { it.key == key }
    val plan = PreviewCommands.plan(current != null, request.saved, request.file, request.project.isPackage, injectFailed)
    var built = current
    if (plan.build || built == null) built = build(request, key)
    if (plan.launch || current == null) {
      host = null
      launch(built)
    }
    host = built
    return try {
      inject(request, built)
    } catch (e: InjectFailed) {
      host = null
      if (injectFailed) throw Failed(SwiftBundle.message("preview.error.load", e.message.orEmpty()), e)
      preview(request, injectFailed = true)
    }
  }

  /** Shows preview [index] of the library already loaded. */
  fun show(index: Int): PreviewResult = send("show", PreviewSource.symbol(index)).fold(
    { PreviewResult.Live },
    { PreviewResult.Failure(SwiftBundle.message("preview.error.load", it.message.orEmpty())) },
  )

  /** Forwards a click at a screenshot pixel; the agent answers in the background. */
  fun tap(x: Int, y: Int) {
    if (host != null) write("tap", x.toString(), y.toString())
  }

  fun scroll(x: Int, y: Int, dx: Int, dy: Int) {
    if (host != null) write("scroll", x.toString(), y.toString(), dx.toString(), dy.toString())
  }

  /** The simulator's screen now, or null when there is no host or simctl failed. */
  fun screenshot(): BufferedImage? {
    val host = host ?: return null
    val file = File(host.dir, "screen.png")
    val output = runCatching {
      val screenshot = ExecUtil.execAndGetOutput(PreviewCommands.screenshot(host.udid, file.path), 10_000)
      // Older simctl versions can select the default display without the primary display name.
      if (screenshot.exitCode == 0) screenshot
      else ExecUtil.execAndGetOutput(PreviewCommands.screenshot(host.udid, file.path, primaryDisplay = false), 10_000)
    }.getOrNull()
    return file.takeIf { output?.exitCode == 0 && it.isFile }?.let { runCatching { ImageIO.read(it) }.getOrNull() }
  }

  private fun build(request: Request, key: String): Host {
    val project = request.project
    val dir = File(project.dir, ".build/phantom-preview").apply { mkdirs() }
    val derived = File(dir, "DerivedData")
    val cache = File(dir, "modules.json")
    // Xcode logs a module's compile command only when it compiles it: without the cache of an earlier build, start clean
    if (!cache.isFile) derived.deleteRecursively()
    val list = run(PreviewCommands.list(project), 120_000)
    val scheme = PreviewCommands.scheme(XcodeBuildServer.parseSchemes(list.stdout), project)
      ?: throw Failed(SwiftBundle.message("preview.error.scheme") + "\n" + list.stderr)
    val output = run(PreviewCommands.xcodebuild(project, scheme, request.udid, derived.path), 3_600_000)
    if (output.exitCode != 0) throw Failed(SwiftBundle.message("preview.error.build") + "\n" + PreviewSource.errors(output.stdout + output.stderr))
    val type = object : TypeToken<List<SwiftModuleFlags>>() {}.type
    val cached: List<SwiftModuleFlags> = runCatching { Gson().fromJson<List<SwiftModuleFlags>>(cache.readText(), type) }.getOrNull().orEmpty()
    val parsed = PreviewCommands.parseDriverCommands(output.stdout)
    val modules = parsed + cached.filter { old -> parsed.none { it.module == old.module } }
    cache.writeText(Gson().toJson(modules))
    val products = File(derived, "Build/Products/Debug-iphonesimulator").path
    val app = File(dir, "app.json")
    if (!project.isPackage) {
      val settings = run(PreviewCommands.xcodebuild(project, scheme, request.udid, derived.path, settings = true), 300_000)
      val (path, id) = PreviewCommands.app(settings.stdout) ?: throw Failed(SwiftBundle.message("preview.error.app", scheme))
      app.writeText(path + "\n" + id)
    }
    return Host(key, project, request.udid, dir, modules, products)
  }

  private fun launch(host: Host) {
    val agent = agent()
    val boot = run(PreviewCommands.boot(host.udid), 300_000)
    if (boot.exitCode != 0) throw Failed(boot.stderr.ifBlank { boot.stdout })
    val (app, bundleId) = if (host.project.isPackage) hostApp() to PreviewCommands.HOST_BUNDLE_ID
    else File(host.dir, "app.json").readLines().let { it[0] to it[1] }
    check(run(PreviewCommands.install(host.udid, app), 300_000))
    File(host.dir, "status").delete()
    File(host.dir, "command").delete()
    check(run(PreviewCommands.launch(host.udid, bundleId, agent.path, host.dir.path), 120_000))
  }

  private fun inject(request: Request, host: Host): PreviewResult {
    val module = PreviewCommands.moduleOf(request.file, host.modules)
      ?: throw Failed(SwiftBundle.message("preview.error.module", File(request.file).name))
    val generated = File(host.dir, "generated").apply { mkdirs() }
    generation++
    generated.listFiles()?.filter { it.name.startsWith("Preview") && !it.name.startsWith("Preview${generation - 1}.") }?.forEach { it.delete() }
    val source = File(generated, "Preview$generation.swift")
    source.writeText(PreviewSource.dylib(request.text, module.module, request.previews))
    val library = File(generated, "Preview$generation.dylib")
    val objects = if (host.project.isPackage) File(host.products).listFiles { f -> f.extension == "o" }?.map { it.path }.orEmpty() else emptyList()
    val compile = run(PreviewCommands.dylib(module, arch, host.products, source.path, library.path, objects), 600_000)
    if (compile.exitCode != 0) throw Failed(PreviewSource.errors(compile.stdout + compile.stderr, source.path, request.file))
    send("load", library.path, PreviewSource.symbol(request.index)).onFailure { throw InjectFailed(it.message.orEmpty()) }
    return PreviewResult.Live
  }

  // The agent library and the package host app are built once per plugin version into the user's caches
  private fun support(): File {
    val swift = resource("PhantomPreviewAgent.swift")
    val dir = File(System.getProperty("user.home"), "Library/Caches/Phantom/swift-preview/" + Integer.toHexString((swift + resource("main.swift")).hashCode()))
    return dir.apply { mkdirs() }
  }

  private fun agent(): File {
    val dir = support()
    val agent = File(dir, PreviewCommands.AGENT + ".dylib")
    if (agent.isFile) return agent
    File(dir, "agent.swift").writeText(resource("PhantomPreviewAgent.swift"))
    File(dir, "init.c").writeText(resource("PhantomPreviewAgentInit.c"))
    PreviewCommands.agent(arch, "$dir/agent.swift", "$dir/init.c", dir.path).forEach { check(run(it, 300_000)) }
    return agent
  }

  private fun hostApp(): String {
    val app = File(support(), PreviewCommands.HOST + ".app")
    if (File(app, PreviewCommands.HOST).isFile) return app.path
    app.mkdirs()
    File(app, "Info.plist").writeText(PreviewCommands.hostInfoPlist())
    File(support(), "main.swift").writeText(resource("main.swift"))
    check(run(PreviewCommands.host(arch, File(support(), "main.swift").path, app.path), 300_000))
    return app.path
  }

  private fun resource(name: String): String = javaClass.getResource("/preview/$name")!!.readText()

  private fun check(output: ProcessOutput) {
    if (output.exitCode != 0) throw Failed(PreviewSource.errors(output.stdout + output.stderr))
  }

  /** Writes a command and waits for the agent's answer; a host that does not answer has crashed or never started. */
  @Synchronized
  private fun send(vararg words: String): Result<Unit> {
    val host = host ?: return Result.failure(IllegalStateException("no host"))
    val seq = write(*words)
    val status = File(host.dir, "status")
    val deadline = System.currentTimeMillis() + ANSWER_TIMEOUT_MS
    while (System.currentTimeMillis() < deadline && !cancelled) {
      val text = runCatching { status.readText() }.getOrNull()
      text?.let { PreviewCommands.status(it, seq) }?.let { return it }
      Thread.sleep(50)
    }
    return Result.failure(IllegalStateException(SwiftBundle.message("preview.error.noAnswer")))
  }

  // Written to a temporary file and moved, so the agent never reads half a command
  @Synchronized
  private fun write(vararg words: String): Int {
    val dir = host?.dir ?: return 0
    val temporary = File(dir, "command.tmp")
    temporary.writeText(PreviewCommands.command(++seq, *words))
    Files.move(temporary.toPath(), File(dir, "command").toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    return seq
  }

  private fun run(commandLine: GeneralCommandLine, timeoutMs: Int): ProcessOutput {
    if (cancelled) throw Failed(SwiftBundle.message("preview.cancelled"))
    val handler = CapturingProcessHandler(commandLine)
    running = handler
    val output = handler.runProcess(timeoutMs, true)
    running = null
    if (cancelled) throw Failed(SwiftBundle.message("preview.cancelled"))
    return output
  }

  companion object {
    private const val ANSWER_TIMEOUT_MS = 15_000L

    /** Null with full Xcode selected, else why previews cannot run (only the Command Line Tools). */
    fun xcodeProblem(): String? {
      val dir = runCatching { ExecUtil.execAndGetOutput(GeneralCommandLine("xcode-select", "-p"), 10_000).stdout.trim() }.getOrDefault("")
      return if (PreviewCommands.isFullXcode(dir)) null else SwiftBundle.message("preview.error.xcode", dir)
    }
  }
}
