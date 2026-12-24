// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.openapi.vfs.VirtualFile
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/** Where Cargo packages are, read from the file system only: nothing here runs cargo. */
object CargoProjects {
  private const val MAX_DEPTH = 3
  private val SKIPPED = setOf("target", "node_modules", "build")

  /** The directory of the nearest Cargo.toml above [file]. */
  fun manifestDirectory(file: VirtualFile): VirtualFile? =
    generateSequence(if (file.isDirectory) file else file.parent) { it.parent }.firstOrNull { it.findChild("Cargo.toml") != null }

  /**
   * The Cargo.toml files for rust-analyzer's linkedProjects when [root] has none itself: rust-analyzer then looks only
   * one folder down, so a folder holding packages deeper gets them listed, up to [MAX_DEPTH] levels down. A package's
   * subfolders are not searched; its workspace members come from cargo metadata.
   */
  fun linkedManifests(root: Path): List<String> {
    if (root.resolve("Cargo.toml").isRegularFile()) return emptyList()
    val found = mutableListOf<String>()
    fun walk(dir: Path, depth: Int) {
      val children = runCatching { Files.list(dir).use { stream -> stream.filter { it.isDirectory() }.sorted().toList() } }.getOrDefault(emptyList())
      for (child in children) {
        if (child.name.startsWith(".") || child.name in SKIPPED) continue
        val manifest = child.resolve("Cargo.toml")
        if (manifest.isRegularFile()) found += manifest.toString() else if (depth > 1) walk(child, depth - 1)
      }
    }
    walk(root, MAX_DEPTH)
    return found
  }

  /** The name in the [package] table of a Cargo.toml, which is also the name of its src/main.rs binary. */
  fun packageName(manifest: String): String? {
    var table = ""
    for (line in manifest.lineSequence().map { it.trim() }) {
      if (line.startsWith("[")) table = line.substringBefore(']') + "]"
      if (table == "[package]") NAME.matchEntire(line)?.let { return it.groupValues[1] }
    }
    return null
  }

  /** The [[bin]] tables of a Cargo.toml that set a path: that path, relative to the package, to the binary's name. */
  fun binaryPaths(manifest: String): Map<String, String> {
    val binaries = mutableListOf<MutableMap<String, String>>()
    var inBinary = false
    for (line in manifest.lineSequence().map { it.trim() }) {
      if (line.startsWith("[")) {
        inBinary = line.startsWith("[[bin]]")
        if (inBinary) binaries += mutableMapOf<String, String>()
      } else if (inBinary) {
        BINARY_ENTRY.matchEntire(line)?.let { binaries.last()[it.groupValues[1]] = it.groupValues[2] }
      }
    }
    return binaries.filter { "path" in it && "name" in it }.associate { it.getValue("path").removePrefix("./") to it.getValue("name") }
  }

  private val BINARY_ENTRY = Regex("""(name|path)\s*=\s*["']([^"']+)["'].*""")
  private val NAME = Regex("""name\s*=\s*["']([^"']+)["'].*""")
}
