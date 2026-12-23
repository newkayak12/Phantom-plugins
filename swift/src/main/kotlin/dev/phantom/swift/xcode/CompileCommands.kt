// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.xcode

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.nio.file.Path

/**
 * sourcekit-lsp reads compile_commands.json natively, so the compiler invocations that `xcodebuild build` prints give an
 * Xcode project semantic features without a build server. Each entry is one source file with the full command that
 * compiles it, as clang's JSON compilation database defines.
 */
object CompileCommands {
  const val FILE = "compile_commands.json"

  data class Entry(val directory: String, val file: String, val arguments: List<String>)

  // Build steps whose indented lines hold a compiler command. CompileSwiftSources is Xcode 14 and older; SwiftDriver
  // is Xcode 15 and newer, which runs the driver in-process as builtin-SwiftDriver
  private val STEPS = listOf("SwiftDriver ", "CompileSwiftSources ", "CompileC ")

  /**
   * Entries for every .swift and C-family file compiled in [log], the output of `xcodebuild build`. Swift file lists
   * passed as `@file` response files are read with [readFileList] (null when it is gone), because sourcekit-lsp looks
   * a file up by the paths in the arguments. A file compiled twice (two architectures) keeps its first command.
   */
  fun parse(log: String, readFileList: (Path) -> List<String>?): List<Entry> {
    val entries = LinkedHashMap<String, Entry>()
    var inStep = false
    var directory: String? = null
    for (line in log.lineSequence()) {
      if (line.isEmpty()) continue
      if (!line[0].isWhitespace()) {
        inStep = STEPS.any { line.startsWith(it) }
        directory = null
        continue
      }
      if (!inStep) continue
      val trimmed = line.trim()
      if (trimmed.startsWith("cd ")) {
        directory = tokenize(trimmed.removePrefix("cd ")).firstOrNull()
        continue
      }
      val dir = directory ?: continue
      for (entry in commandEntries(tokenize(trimmed), dir, readFileList)) entries.putIfAbsent(entry.file, entry)
    }
    return entries.values.toList()
  }

  private fun commandEntries(tokens: List<String>, dir: String, readFileList: (Path) -> List<String>?): List<Entry> {
    val command = if (tokens.firstOrNull() == "builtin-SwiftDriver") tokens.dropWhile { it != "--" }.drop(1) else tokens
    val tool = command.firstOrNull()?.substringAfterLast('/') ?: return emptyList()
    return when (tool) {
      "swiftc" -> {
        val arguments = command.flatMap { arg ->
          if (arg.startsWith("@")) readFileList(resolve(dir, arg.substring(1))) ?: listOf(arg) else listOf(arg)
        }
        val files = arguments.drop(1).filter { it.endsWith(".swift") && !it.startsWith("-") }
        files.map { Entry(dir, resolve(dir, it).toString(), arguments) }
      }
      "clang", "clang++" -> {
        val source = command.getOrNull(command.indexOf("-c") + 1)?.takeIf { command.contains("-c") } ?: return emptyList()
        listOf(Entry(dir, resolve(dir, source).toString(), command))
      }
      else -> emptyList()
    }
  }

  private fun resolve(dir: String, path: String): Path = Path.of(dir).resolve(path).normalize()

  /** Splits a command line as xcodebuild prints it: backslash escapes (`\ `, `\=`) and single or double quotes. */
  fun tokenize(line: String): List<String> =
    TOKEN.findAll(line).map { token ->
      PART.replace(token.value) { part ->
        val (escaped, single, double) = part.destructured
        when {
          escaped.isNotEmpty() -> escaped
          part.value.startsWith("'") -> single
          part.value.startsWith("\"") -> ESCAPE.replace(double) { it.groupValues[1] }
          else -> part.value
        }
      }
    }.toList()

  private val TOKEN = Regex("""(?:\\.|'[^']*'|"(?:\\.|[^"\\])*"|[^\s'"\\])+""")
  private val PART = Regex("""\\(.)|'([^']*)'|"((?:\\.|[^"\\])*)"|[^\s'"\\]""")
  private val ESCAPE = Regex("""\\(.)""")

  /**
   * [fresh] entries, then those of [existing] (a compile_commands.json) for other files. An incremental build prints
   * only the targets it recompiles, so a refresh must not drop the files of targets that were up to date.
   */
  fun merge(existing: String?, fresh: List<Entry>): List<Entry> {
    val files = fresh.mapTo(HashSet()) { it.file }
    val old = runCatching {
      JsonParser.parseString(existing.orEmpty()).asJsonArray.map { element ->
        val o = element.asJsonObject
        Entry(o["directory"].asString, o["file"].asString, o.getAsJsonArray("arguments").map { it.asString })
      }
    }.getOrDefault(emptyList())
    return fresh + old.filter { it.file !in files }
  }

  fun toJson(entries: List<Entry>): String = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(entries)
}
