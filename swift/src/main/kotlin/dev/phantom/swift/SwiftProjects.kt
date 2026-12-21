// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VirtualFile

/** A Swift project has Package.swift, an .xcodeproj or an .xcworkspace in its directory: one look at its children. */
object SwiftProjects {
  fun isSwiftProject(project: Project): Boolean = project.guessProjectDir()?.let(::isSwiftDirectory) == true

  fun isSwiftDirectory(dir: VirtualFile): Boolean =
    dir.findChild("Package.swift") != null || dir.children.any { it.isDirectory && it.extension in setOf("xcodeproj", "xcworkspace") }
}
