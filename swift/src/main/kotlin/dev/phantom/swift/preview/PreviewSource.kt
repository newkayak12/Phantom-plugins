// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.preview

import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import dev.phantom.swift.xcode.XcodeBuildServer

/**
 * Where a previewed file is built: a Swift package ([container] null; [target] the folder under Sources) or an Xcode
 * project or workspace ([container] its name) in [dir].
 */
data class PreviewProject(val dir: String, val container: String?, val target: String? = null) {
  val isPackage: Boolean get() = container == null

  companion object {
    /** The package whose Sources/<target> holds [file], else the nearest folder above it, up to [root], with an Xcode project. */
    fun of(file: VirtualFile, root: VirtualFile?): PreviewProject? {
      var dir = file.parent
      while (dir != null) {
        val sources = dir.parent ?: break
        val packageDir = sources.parent
        if (sources.name == "Sources" && packageDir?.findChild("Package.swift") != null) return PreviewProject(packageDir.path, null, dir.name)
        dir = sources
      }
      dir = file.parent
      while (dir != null && (root == null || VfsUtilCore.isAncestor(root, dir, false))) {
        XcodeBuildServer.container(dir)?.let { return PreviewProject(dir.path, it.name) }
        dir = dir.parent
      }
      return null
    }
  }
}

/**
 * The Swift source of a preview library: the previewed file compiled again on its own, as InjectionIII does, into a
 * module of its own that `@testable import`s the file's module for everything else. Declarations of the file shadow
 * the module's older copies, so the preview shows the file as saved while the rest of the app keeps running. Each
 * preview becomes a C function returning a retained UIHostingController, which the agent in the host app calls.
 */
object PreviewSource {
  /** The C symbol of preview [index], the same in every generation so that switching previews needs no rebuild. */
  fun symbol(index: Int): String = "phantom_preview_$index"

  /**
   * [text] with its `#Preview` macros blanked out (Xcode's macro plugin is not needed, and the copies would register
   * twice) and `@main` dropped (the host app has its own entry point). Imports go on the first line and everything
   * else keeps its line and column, so compiler errors point at the user's file. Thunks are appended at the end.
   */
  fun dylib(text: String, module: String, previews: List<SwiftPreview>): String {
    val source = StringBuilder(text)
    for (preview in previews) {
      if (preview.body == null) continue
      for (i in preview.offset until preview.end.coerceAtMost(source.length)) if (source[i] != '\n') source.setCharAt(i, ' ')
    }
    val body = MAIN.replace(source) { it.value.replace(Regex("@(main|UIApplicationMain)\\b")) { m -> " ".repeat(m.value.length) } }
    val thunks = previews.mapIndexed { i, preview ->
      val view = preview.body?.replace("@Previewable", "") ?: " ${preview.provider}.previews "
      """
      |
      |@MainActor @ViewBuilder
      |private func phantomPreview$i() -> some View {$view}
      |
      |@_cdecl("${symbol(i)}")
      |public func phantomPreviewController$i() -> UnsafeMutableRawPointer {
      |  // The agent calls this on the main thread; an address is Sendable, a pointer is not
      |  let address = MainActor.assumeIsolated {
      |    UInt(bitPattern: Unmanaged.passRetained(UIHostingController(rootView: AnyView(phantomPreview$i())) as UIViewController).toOpaque())
      |  }
      |  return UnsafeMutableRawPointer(bitPattern: address)!
      |}
      |""".trimMargin()
    }
    return "@testable import ${moduleName(module)}; import SwiftUI; import UIKit; " + body + "\n" + thunks.joinToString("")
  }

  // An @main or @UIApplicationMain attribute at the start of a line (possibly after other attributes on that line)
  private val MAIN = Regex("(?m)^[ \\t]*(@\\w+[ \\t]+)*@(main|UIApplicationMain)\\b")

  // The module name of a target: characters other than letters, digits and _ become _
  internal fun moduleName(target: String): String =
    target.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("").let { if (it.first().isDigit()) "_$it" else it }

  /** The compiler's error lines and their notes, with [generated] named as [original]; the output's end when there are none. */
  fun errors(output: String, generated: String? = null, original: String? = null): String {
    val plain = output.replace(Regex("\u001B\\[[0-9;]*m"), "").let { if (generated != null && original != null) it.replace(generated, original) else it }
    val lines = plain.lines().filter { ": error:" in it || ": note:" in it }
    return lines.distinct().joinToString("\n").ifEmpty { plain.lines().takeLast(30).joinToString("\n") }
  }
}
