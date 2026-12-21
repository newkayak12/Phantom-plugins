// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.debug

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.runners.ExecutionEnvironmentBuilder
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.redhat.devtools.lsp4ij.dap.DebugAdapterManager
import dev.phantom.swift.SwiftToolchain
import dev.phantom.swift.run.SwiftPmCommand
import dev.phantom.swift.run.SwiftPmConfigurationType
import dev.phantom.swift.run.SwiftPmRunConfiguration
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class LldbDapDebugTest : BasePlatformTestCase() {
  private fun configuration(command: SwiftPmCommand, dir: String): SwiftPmRunConfiguration {
    val type = ConfigurationTypeUtil.findConfigurationType(SwiftPmConfigurationType::class.java)
    return (type.configurationFactories.single().createTemplateConfiguration(project) as SwiftPmRunConfiguration).apply {
      options.command = command
      options.product = "Hello"
      options.arguments = "one \"two words\""
      options.packageDirectory = dir
    }
  }

  fun testDebugAdapterIsRegisteredForSwiftFiles() {
    val server = DebugAdapterManager.getInstance().getDebugAdapterServerById(LldbDapDescriptorFactory.ID)
    assertNotNull(server)
    assertTrue(server!!.factory.isDebuggableFile(myFixture.addFileToProject("a.swift", "").virtualFile, project))
    assertFalse(server.factory.isDebuggableFile(myFixture.addFileToProject("a.txt", "").virtualFile, project))
  }

  fun testOnlyRunIsDebugged() {
    assertTrue(configuration(SwiftPmCommand.RUN, "/tmp").canRun(DefaultDebugExecutor.EXECUTOR_ID))
    assertFalse(configuration(SwiftPmCommand.RUN, "/tmp").canRun(DefaultRunExecutor.EXECUTOR_ID))
    assertFalse(configuration(SwiftPmCommand.TEST, "/tmp").canRun(DefaultDebugExecutor.EXECUTOR_ID))
  }

  // A real session with the installed lldb-dap: the descriptor's command builds the product and the launch request
  // runs it with its arguments. Skipped where the toolchain is missing.
  fun testLaunchesTheBuiltProductInLldbDap() {
    if (SwiftToolchain.find("swift", null) == null || SwiftToolchain.find("lldb-dap", null) == null) return
    val dir = Files.createTempDirectory("swiftdap").toFile()
    File(dir, "Package.swift").writeText(
      "// swift-tools-version: 5.9\nimport PackageDescription\nlet package = Package(name: \"Hello\", targets: [.executableTarget(name: \"Hello\")])\n",
    )
    File(dir, "Sources/Hello").mkdirs()
    File(dir, "Sources/Hello/main.swift").writeText("print(\"args: \\(CommandLine.arguments.dropFirst().joined(separator: \"|\"))\")\n")
    val run = configuration(SwiftPmCommand.RUN, dir.path)
    val environment = ExecutionEnvironmentBuilder.create(project, DefaultDebugExecutor.getDebugExecutorInstance(), run).build()
    val descriptor = run.debugAdapterServer!!.factory.createDebugAdapterDescriptor(run.options, environment) as LldbDapDescriptor

    val process = descriptor.commandLine().createProcess()
    try {
      val dap = Dap(process.inputStream, process.outputStream)
      // Kills a session that hangs, so that the read below ends instead of the test run
      val watchdog = Thread { if (!process.waitFor(120, TimeUnit.SECONDS)) process.destroyForcibly() }.apply { start() }
      dap.send("initialize", mapOf("adapterID" to "swift", "pathFormat" to "path", "linesStartAt1" to true, "columnsStartAt1" to true))
      assertEquals(true, dap.read()?.get("success")?.asBoolean)
      dap.send("launch", descriptor.dapParameters)
      val output = StringBuilder()
      while (dap.read()?.get("event")?.asString != "initialized") Unit
      dap.send("configurationDone", emptyMap<String, Any>())
      while (true) {
        val message = dap.read() ?: break
        if (message.get("event")?.asString == "output") output.append(message.getAsJsonObject("body").get("output").asString)
        if (message.get("event")?.asString in setOf("exited", "terminated")) break
      }
      assertTrue(output.toString(), output.contains("args: one|two words"))
      watchdog.interrupt()
    } finally {
      process.destroy()
      process.waitFor(10, TimeUnit.SECONDS)
    }
  }

  private class Dap(private val input: InputStream, private val output: java.io.OutputStream) {
    private var seq = 1

    fun send(command: String, arguments: Any) {
      val body = Gson().toJson(mapOf("seq" to seq++, "type" to "request", "command" to command, "arguments" to arguments)).toByteArray()
      output.write("Content-Length: ${body.size}\r\n\r\n".toByteArray() + body)
      output.flush()
    }

    fun read(): JsonObject? {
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
}
