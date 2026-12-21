// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VirtualFile

/**
 * A Swift project has Package.swift, an .xcodeproj or an .xcworkspace in its directory or in a subfolder up to
 * [MAX_DEPTH] levels down, so a folder holding several projects counts. Hidden folders, build output and SwiftPM
 * checkouts are skipped to keep the walk small.
 */
object SwiftProjects {
  private const val MAX_DEPTH = 3
  private val SKIPPED = setOf("node_modules", "build", "Pods", "DerivedData", "Carthage")

  fun isSwiftProject(project: Project): Boolean = project.guessProjectDir()?.let { containsSwiftDirectory(it, MAX_DEPTH) } == true

  fun containsSwiftDirectory(dir: VirtualFile, depth: Int = MAX_DEPTH): Boolean =
    isSwiftDirectory(dir) ||
      depth > 0 &&
      dir.children.any { it.isDirectory && !it.name.startsWith(".") && it.name !in SKIPPED && containsSwiftDirectory(it, depth - 1) }

  fun isSwiftDirectory(dir: VirtualFile): Boolean =
    dir.findChild("Package.swift") != null || dir.children.any { it.isDirectory && it.extension in setOf("xcodeproj", "xcworkspace") }
}
