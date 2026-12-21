// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.execution.process.ProcessOutput
import java.nio.file.Path

data class AdbDevice(val serial: String, val state: String, val model: String?) {
  val isEmulator: Boolean get() = serial.startsWith("emulator-")
}

/** Parsers for the text the SDK tools print; kept apart from process handling so they are tested with recorded output. */
object AdbOutput {
  /** `adb devices -l`: a header, then "serial state key:value ...", with daemon notices starting with "*". */
  fun parseDevices(text: String): List<AdbDevice> = text.lineSequence()
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("*") && !it.startsWith("List of devices") }
    .mapNotNull { line ->
      val parts = line.split(Regex("\\s+"))
      if (parts.size < 2) return@mapNotNull null
      val model = parts.drop(2).firstOrNull { it.startsWith("model:") }?.removePrefix("model:")?.replace('_', ' ')
      AdbDevice(parts[0], parts[1], model)
    }
    .toList()

  /** `emulator -list-avds`: one name per line; newer emulators add log lines such as "INFO    | ...". */
  fun parseAvds(text: String): List<String> = text.lineSequence()
    .map { it.trim() }
    .filter { it.isNotEmpty() && '|' !in it && ' ' !in it }
    .toList()

  /** `adb -s emulator-5554 emu avd name`: the AVD name, then "OK". */
  fun parseAvdName(text: String): String? = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && it != "OK" }
}

/** Runs one SDK tool and waits for it; callers stay off the EDT. */
object SdkTools {
  private const val TIMEOUT_MS = 15_000

  fun run(tool: Path, vararg args: String): ProcessOutput =
    CapturingProcessHandler(GeneralCommandLine(tool.toString(), *args)).runProcess(TIMEOUT_MS)

  /** The emulator keeps running after the IDE closes, like one started from a terminal, so its output is discarded. */
  fun startEmulator(sdk: Path, avd: String) {
    ProcessBuilder(AndroidSdk.emulator(sdk).toString(), "-avd", avd)
      .redirectErrorStream(true)
      .redirectOutput(ProcessBuilder.Redirect.DISCARD)
      .start()
  }
}
