// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.xcode

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Path

class CompileCommandsTest {
  private val log = javaClass.getResource("/xcodebuild/build.txt")!!.readText()
  private val fileList = Path.of("/tmp/DerivedData/Build/Intermediates.noindex/Demo.build/Debug-iphonesimulator/Demo.build/Objects-normal/arm64/Demo.SwiftFileList")
  private val readFileList = { path: Path ->
    if (path == fileList) listOf("/work/Demo App/Demo/DemoApp.swift", "/work/Demo App/Demo/ContentView.swift") else null
  }

  @Test
  fun everyCompiledFileGetsAnEntry() {
    val entries = CompileCommands.parse(log, readFileList)
    assertEquals(
      listOf(
        "/work/Demo App/Bridge/Legacy.m",
        "/work/Demo App/Demo/DemoApp.swift",
        "/work/Demo App/Demo/ContentView.swift",
        "/work/Demo App/Widget/Widget.swift",
        "/work/Demo App/Widget/Provider.swift",
      ),
      entries.map { it.file },
    )
    assertEquals(setOf("/work/Demo App"), entries.map { it.directory }.toSet())
  }

  @Test
  fun swiftArgumentsDropTheBuiltinDriverAndExpandTheFileList() {
    val demo = CompileCommands.parse(log, readFileList).first { it.file.endsWith("DemoApp.swift") }
    assertEquals("/Applications/Xcode.app/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr/bin/swiftc", demo.arguments.first())
    assertEquals(listOf("-module-name", "Demo", "-Onone", "-enforce-exclusivity=checked", "/work/Demo App/Demo/DemoApp.swift"), demo.arguments.subList(1, 6))
    assertEquals("/work/Demo App/Demo/Demo-Bridging-Header.h", demo.arguments[demo.arguments.indexOf("-import-objc-header") + 1])
  }

  @Test
  fun aMissingFileListKeepsTheResponseFileAndYieldsNoSwiftEntries() {
    val files = CompileCommands.parse(log) { null }.map { it.file }
    assertEquals(3, files.size)
  }

  @Test
  fun clangEntryKeepsTheCommand() {
    val legacy = CompileCommands.parse(log, readFileList).first()
    assertEquals("-x", legacy.arguments[1])
    assertEquals("-I/work/Demo App/Bridge/include", legacy.arguments.first { it.startsWith("-I") })
  }

  @Test
  fun tokenizeHandlesEscapesAndQuotes() {
    assertEquals(listOf("a b", "c=d", "e f", "g'h", ""), CompileCommands.tokenize("""a\ b c\=d "e f" 'g'"'"'h' ''"""))
  }

  @Test
  fun mergeKeepsOtherFilesAndReplacesFreshOnes() {
    val old = listOf(
      CompileCommands.Entry("/w", "/w/A.swift", listOf("swiftc", "old")),
      CompileCommands.Entry("/w", "/w/B.swift", listOf("swiftc", "old")),
    )
    val fresh = listOf(CompileCommands.Entry("/w", "/w/A.swift", listOf("swiftc", "new")))
    val merged = CompileCommands.merge(CompileCommands.toJson(old), fresh)
    assertEquals(listOf("new", "old"), merged.map { it.arguments.last() })
    assertEquals(fresh, CompileCommands.merge("not json", fresh))
  }

  @Test
  fun jsonHasTheCompilationDatabaseKeys() {
    val json = CompileCommands.toJson(listOf(CompileCommands.Entry("/w", "/w/A.swift", listOf("swiftc", "A.swift"))))
    val entry = JsonParser.parseString(json).asJsonArray.single().asJsonObject
    assertEquals(setOf("directory", "file", "arguments"), entry.keySet())
  }
}
