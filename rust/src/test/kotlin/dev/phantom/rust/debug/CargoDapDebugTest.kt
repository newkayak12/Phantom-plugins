// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.debug

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.runners.ExecutionEnvironmentBuilder
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.util.SystemInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.redhat.devtools.lsp4ij.dap.DebugAdapterManager
import dev.phantom.rust.RustBundle
import dev.phantom.rust.RustToolchain
import dev.phantom.rust.run.CargoCommand
import dev.phantom.rust.run.CargoConfigurationType
import dev.phantom.rust.run.CargoRunConfiguration
import dev.phantom.rust.run.CargoRunConfigurationOptions
import dev.phantom.rust.run.programArguments
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class CargoDapDebugTest : BasePlatformTestCase() {
  private fun configuration(command: CargoCommand, dir: String = "/tmp", setup: CargoRunConfigurationOptions.() -> Unit = {}): CargoRunConfiguration {
    val type = ConfigurationTypeUtil.findConfigurationType(CargoConfigurationType::class.java)
    return (type.configurationFactories.single().createTemplateConfiguration(project) as CargoRunConfiguration).apply {
      options.command = command
      options.directory = dir
      options.setup()
    }
  }

  private fun descriptor(run: CargoRunConfiguration): CargoDapDescriptor {
    val environment = ExecutionEnvironmentBuilder.create(project, DefaultDebugExecutor.getDebugExecutorInstance(), run).build()
    return run.debugAdapterServer!!.factory.createDebugAdapterDescriptor(run.options, environment) as CargoDapDescriptor
  }

  fun testDebugAdapterIsRegisteredForRustFiles() {
    val server = DebugAdapterManager.getInstance().getDebugAdapterServerById(CargoDapDescriptorFactory.ID)!!
    assertTrue(server.factory.isDebuggableFile(myFixture.addFileToProject("a.rs", "").virtualFile, project))
    assertFalse(server.factory.isDebuggableFile(myFixture.addFileToProject("a.txt", "").virtualFile, project))
  }

  fun testRunAndTestAreDebugged() {
    if (SystemInfo.isWindows) return
    assertTrue(configuration(CargoCommand.RUN).canRun(DefaultDebugExecutor.EXECUTOR_ID))
    assertTrue(configuration(CargoCommand.TEST).canRun(DefaultDebugExecutor.EXECUTOR_ID))
    assertFalse(configuration(CargoCommand.BUILD).canRun(DefaultDebugExecutor.EXECUTOR_ID))
    assertFalse(configuration(CargoCommand.RUN).canRun(DefaultRunExecutor.EXECUTOR_ID))
  }

  // What follows `--` goes to the program, the rest to cargo
  fun testArgumentsAreSplit() {
    val run = configuration(CargoCommand.RUN) { bin = "tool"; arguments = "--features a -- x \"b c\"" }
    assertEquals(listOf("build", "--bin", "tool", "--features", "a"), run.buildParameters())
    assertEquals(listOf("x", "b c"), run.options.programArguments())
    val test = configuration(CargoCommand.TEST) { packageName = "app"; testFilter = "tests::a"; arguments = "-- --exact" }
    assertEquals(listOf("test", "--no-run", "--package", "app"), test.buildParameters())
    assertEquals(listOf("--exact"), test.options.programArguments())
    assertEquals("settings set -- target.run-args \"b c\" \"\\\"q\\\"\" \"\\`\\\\\"", CargoDapDescriptor.runArguments(listOf("b c", "\"q\"", "`\\")))
  }

  /** A package with two binaries and tests with the same name in different binaries, or null without cargo and lldb-dap. */
  private fun samplePackage(): File? {
    if (SystemInfo.isWindows || RustToolchain.find("cargo") == null) return null
    val probe = GeneralCommandLine("/bin/sh", "-c", "xcrun --find lldb-dap || command -v lldb-dap")
    if (ExecUtil.execAndGetOutput(probe).exitCode != 0) return null
    // The debug information has the real path, which /tmp and /var on macOS are not
    val dir = Files.createTempDirectory("cargo dap").toRealPath().toFile()
    fun file(path: String, text: String) = File(dir, path).apply { parentFile.mkdirs() }.writeText(text)
    file("Cargo.toml", "[package]\nname = \"hello\"\nversion = \"0.1.0\"\nedition = \"2021\"\n")
    file("src/main.rs", MAIN)
    file("src/bin/other.rs", "fn main() {}\n")
    file("tests/api.rs", "#[test]\nfn adds_more() {\n    let answer = 42;\n    assert_eq!(answer, 42);\n}\n")
    return dir
  }

  fun testStopsInABinaryWithReadableVariables() {
    val dir = samplePackage() ?: return
    val run = configuration(CargoCommand.RUN, dir.path) { bin = "hello"; arguments = "-- one \"two words\"" }
    val session = debug(run, File(dir, "src/main.rs"), 4)
    assertEquals(session.output, "\"hello\"", session.variables["name"])
    assertTrue(session.output, session.output.contains("args: one|two words in " + dir.path))
  }

  // The test is in the third binary cargo builds, and running it needs --exact and that binary's hashed name
  fun testStopsInATest() {
    val dir = samplePackage() ?: return
    val run = configuration(CargoCommand.TEST, dir.path) { testFilter = "adds_more"; arguments = "-- --exact" }
    val session = debug(run, File(dir, "tests/api.rs"), 4)
    assertEquals(session.output, "42", session.variables["answer"])
    assertTrue(session.output, session.output.contains("1 passed"))
  }

  fun testSaysWhatCannotBeDebugged() {
    val dir = samplePackage() ?: return
    fun failure(run: CargoRunConfiguration) = ExecUtil.execAndGetOutput(descriptor(run).commandLine(), 300_000).also { assertEquals(1, it.exitCode) }.stderr
    assertTrue(failure(configuration(CargoCommand.RUN, dir.path)).contains(RustBundle.message("debug.error.severalBinaries")))
    assertTrue(failure(configuration(CargoCommand.TEST, dir.path) { testFilter = "missing" }).contains(RustBundle.message("debug.error.noTest")))
  }

  private class Session(val output: String, val variables: Map<String, String>)

  /** A real session as LSP4IJ runs it: the variables where it stopped at [line], and all output until the end. */
  private fun debug(run: CargoRunConfiguration, file: File, line: Int): Session {
    val descriptor = descriptor(run)
    val process = descriptor.commandLine().withRedirectErrorStream(false).createProcess()
    process.errorStream.let { errors -> Thread { errors.readAllBytes() }.start() }
    val watchdog = watchdog(process)
    try {
      val dap = Dap(process.inputStream, process.outputStream)
      val output = StringBuilder()
      var variables = emptyMap<String, String>()
      dap.send("initialize", mapOf("adapterID" to "rust", "pathFormat" to "path", "linesStartAt1" to true, "columnsStartAt1" to true))
      dap.send("launch", descriptor.dapParameters)
      while (true) {
        val (name, body) = dap.readNamed() ?: break
        when (name) {
          "output" -> output.append(body!!.get("output").asString)
          "initialized" -> {
            dap.send("setBreakpoints", mapOf("source" to mapOf("path" to file.path), "breakpoints" to listOf(mapOf("line" to line))))
            dap.send("configurationDone", emptyMap<String, Any>())
          }
          "stopped" -> dap.send("stackTrace", mapOf("threadId" to body!!.get("threadId").asLong, "levels" to 1))
          "stackTrace" -> dap.send("scopes", mapOf("frameId" to firstId(body, "stackFrames", "id")))
          "scopes" -> dap.send("variables", mapOf("variablesReference" to firstId(body, "scopes", "variablesReference")))
          "variables" -> {
            variables = variablesOf(body)
            dap.send("continue", mapOf("threadId" to 0))
          }
          "terminated" -> break
        }
      }
      return Session(output.toString(), variables)
    } finally {
      watchdog.interrupt()
      process.destroy()
      process.waitFor(10, TimeUnit.SECONDS)
    }
  }

  // Kills a session that hangs, so that its reads end instead of the test run
  private fun watchdog(process: Process) =
    Thread { runCatching { if (!process.waitFor(240, TimeUnit.SECONDS)) process.destroyForcibly() } }.apply { start() }

  private fun firstId(body: JsonObject?, list: String, id: String): Long = body!!.getAsJsonArray(list)[0].asJsonObject.get(id).asLong

  private fun variablesOf(body: JsonObject?): Map<String, String> =
    body!!.getAsJsonArray("variables").map { it.asJsonObject }.associate { it.get("name").asString to it.get("value").asString }

  private class Dap(private val input: InputStream, private val output: OutputStream) {
    private var seq = 1

    fun send(command: String, arguments: Any) {
      val body = Gson().toJson(mapOf("seq" to seq++, "type" to "request", "command" to command, "arguments" to arguments)).toByteArray()
      output.write("Content-Length: ${body.size}\r\n\r\n".toByteArray() + body)
      output.flush()
    }

    /** The event's or answered request's name with its body, or null at the end. */
    fun readNamed(): Pair<String, JsonObject?>? = read()?.let { (it.get("event") ?: it.get("command")).asString to it.get("body") as? JsonObject }

    private fun read(): JsonObject? {
      var length = -1
      while (true) {
        val line = readLine() ?: return null
        if (line.isEmpty()) break
        if (line.startsWith("Content-Length:")) length = line.substringAfter(":").trim().toInt()
      }
      return JsonParser.parseString(String(input.readNBytes(length))).asJsonObject
    }

    private fun readLine(): String? {
      val bytes = StringBuilder()
      while (true) {
        val b = input.read()
        if (b < 0) return null
        if (b == '\n'.code) return bytes.toString().trimEnd('\r')
        bytes.append(b.toChar())
      }
    }
  }

  private companion object {
    val MAIN = """
      fn main() {
          let args: Vec<String> = std::env::args().skip(1).collect();
          let name = String::from("hello");
          println!("args: {} in {}", args.join("|"), std::env::var("CARGO_MANIFEST_DIR").unwrap());
          drop(name);
      }

      #[test]
      fn adds() {}
    """.trimIndent()
  }
}
