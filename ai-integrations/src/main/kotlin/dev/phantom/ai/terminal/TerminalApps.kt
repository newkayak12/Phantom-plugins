// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.terminal

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.SystemInfo
import dev.phantom.ai.core.AiState
import dev.phantom.ai.core.PhantomAiBundle
import dev.phantom.ai.launch.LaunchCommand.quote
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * A terminal app that takes the program to run on its command line. On macOS the installed app is started through
 * `open -na` (a new instance, so the arguments reach it), on Linux its binary from the usual directories.
 */
abstract class AppTerminalBackend(
  final override val id: String,
  final override val displayName: String,
  private val macApp: String?,
  private val linuxBinary: String?,
) : TerminalBackend {
  /** The app's arguments that make it run [script]. */
  abstract fun args(script: String): List<String>

  override fun isAvailable() = command("") != null

  /** The command line that opens a window running [script], or null when the app is not installed here. */
  fun command(
    script: String,
    mac: Boolean = SystemInfo.isMac,
    linux: Boolean = SystemInfo.isLinux,
    exists: (String) -> Boolean = { File(it).exists() },
  ): List<String>? {
    val home = System.getProperty("user.home")
    if (mac) {
      val app = macApp?.let { name -> listOf("/Applications/$name.app", "$home/Applications/$name.app").firstOrNull(exists) } ?: return null
      return listOf("open", "-na", app, "--args") + args(script)
    }
    if (!linux) return null
    val dirs = listOf("/usr/bin", "/usr/local/bin", "/snap/bin", "$home/.local/bin")
    val binary = linuxBinary?.let { name -> dirs.map { "$it/$name" }.firstOrNull(exists) } ?: return null
    return listOf(binary) + args(script)
  }

  override fun starter(project: Project): TerminalStarter = ExternalTerminalStarter(displayName, TerminalOpener { script, _ ->
    launch(command(script.toString()) ?: error("$displayName is not installed"))
  })
}

class GhosttyBackend : AppTerminalBackend("ghostty", "Ghostty", "Ghostty", "ghostty") {
  override fun args(script: String) = listOf("-e", script)
}

class WezTermBackend : AppTerminalBackend("wezterm", "WezTerm", "WezTerm", "wezterm") {
  override fun args(script: String) = listOf("start", "--", script)
}

class KittyBackend : AppTerminalBackend("kitty", "Kitty", "kitty", "kitty") {
  override fun args(script: String) = listOf(script)
}

class AlacrittyBackend : AppTerminalBackend("alacritty", "Alacritty", "Alacritty", "alacritty") {
  override fun args(script: String) = listOf("-e", script)
}

/**
 * Warp on macOS. Warp has no command-line option to run a program, so the script goes into a launch configuration that
 * the `warp://launch/` URL opens in a new window; the next agent overwrites the file.
 */
class WarpBackend : TerminalBackend {
  override val id = "warp"
  override val displayName = "Warp"
  override fun isAvailable() =
    SystemInfo.isMac && listOf("/Applications/Warp.app", System.getProperty("user.home") + "/Applications/Warp.app").any { File(it).isDirectory }

  override fun starter(project: Project): TerminalStarter = ExternalTerminalStarter(displayName, TerminalOpener { script, cwd ->
    val dir = Path.of(System.getProperty("user.home"), ".warp", "launch_configurations")
    Files.createDirectories(dir)
    Files.writeString(dir.resolve(CONFIG), launchConfiguration(script.toString(), cwd))
    launch(listOf("open", "warp://launch/$CONFIG"))
  })

  companion object {
    private const val CONFIG = "phantom-agent.yaml"

    /** A Warp launch configuration with one window that runs [script] in [cwd]. */
    fun launchConfiguration(script: String, cwd: String): String = """
      |---
      |name: Phantom agent
      |windows:
      |  - tabs:
      |      - layout:
      |          cwd: ${yaml(cwd)}
      |          commands:
      |            - exec: ${yaml(quote(script))}
      |""".trimMargin()

    private fun yaml(s: String) = "'" + s.replace("'", "''") + "'"
  }
}

/** A command line the user writes in the settings, run by /bin/sh; offered wherever there is one. */
class CustomTerminalBackend : TerminalBackend {
  override val id = "custom"
  override val displayName get() = PhantomAiBundle.message("terminal.backend.custom")
  override fun isAvailable() = !SystemInfo.isWindows

  override fun starter(project: Project): TerminalStarter = ExternalTerminalStarter(displayName, TerminalOpener { script, cwd ->
    val template = AiState.getInstance().state.terminalCommand?.ifBlank { null } ?: error("no custom terminal command")
    launch(listOf("/bin/sh", "-c", command(template, script.toString(), cwd)))
  })

  companion object {
    private val PLACEHOLDER = Regex("""\{(command|cwd)}""")

    /**
     * [template] with {command} and {cwd} replaced by [script] and [cwd], each quoted as one shell word; the script is
     * appended when the template has no {command}.
     */
    fun command(template: String, script: String, cwd: String): String {
      val line = PLACEHOLDER.replace(template) { quote(if (it.groupValues[1] == "command") script else cwd) }
      return if (template.contains("{command}")) line else line + " " + quote(script)
    }
  }
}

private fun launch(args: List<String>) {
  ProcessBuilder(args).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().outputStream.close()
}
