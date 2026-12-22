// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VirtualFile
import com.redhat.devtools.lsp4ij.LanguageServerFactory
import com.redhat.devtools.lsp4ij.server.CannotStartServerException
import com.redhat.devtools.lsp4ij.server.OSProcessStreamConnectionProvider
import com.redhat.devtools.lsp4ij.server.StreamConnectionProvider

/**
 * Starts the toolchain's sourcekit-lsp in the project's directory. LSP4IJ starts it only once a .swift file opens, so
 * there is no project check: a folder holding several packages has Package.swift only in its subfolders, and
 * sourcekit-lsp opens an implicit workspace for the nearest Package.swift (or compile_commands.json) above each file.
 */
class SourceKitLspFactory : LanguageServerFactory {
  override fun createConnectionProvider(project: Project): StreamConnectionProvider {
    val server = SwiftToolchain.find("sourcekit-lsp") ?: throw CannotStartServerException(SwiftBundle.message("lsp.notFound"), null)
    val commandLine = GeneralCommandLine(server.path).withWorkingDirectory(project.guessProjectDir()?.toNioPath())
    return object : OSProcessStreamConnectionProvider(commandLine) {
      // Background indexing builds the modules of local package dependencies, so `import` of a local package resolves
      // without a manual swift build. It is the default since Swift 6.1; toolchains before that need it asked for.
      override fun getInitializationOptions(rootUri: VirtualFile?): Any = mapOf("backgroundIndexing" to true)
    }
  }

  companion object {
    /** The server id in plugin.xml. */
    const val ID = "dev.phantom.swift.sourcekit-lsp"
  }
}
