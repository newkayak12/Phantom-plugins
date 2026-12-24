// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VirtualFile
import com.redhat.devtools.lsp4ij.LanguageServerFactory
import com.redhat.devtools.lsp4ij.server.CannotStartServerException
import com.redhat.devtools.lsp4ij.server.OSProcessStreamConnectionProvider
import com.redhat.devtools.lsp4ij.server.StreamConnectionProvider

/**
 * Starts rust-analyzer in the project's directory. LSP4IJ starts it only once a .rs file opens, so a project without
 * Rust never runs it. Completion, navigation, hover, diagnostics, rename, inlay hints and formatting (rustfmt) are
 * rust-analyzer's; LSP4IJ maps them to the editor.
 */
class RustAnalyzerFactory : LanguageServerFactory {
  override fun createConnectionProvider(project: Project): StreamConnectionProvider {
    val root = project.guessProjectDir()?.toNioPath()
    val server = RustToolchain.findWorking("rust-analyzer", root) ?: throw CannotStartServerException(RustBundle.message("lsp.notFound"), null)
    val commandLine = RustToolchain.commandLine(server).withWorkingDirectory(root)
    val linked = root?.let(CargoProjects::linkedManifests).orEmpty()
    return object : OSProcessStreamConnectionProvider(commandLine) {
      // Without a Cargo.toml in the project directory, rust-analyzer would not find packages more than one folder down
      override fun getInitializationOptions(rootUri: VirtualFile?): Any? = if (linked.isEmpty()) null else mapOf("linkedProjects" to linked)
    }
  }

  companion object {
    /** The server id in plugin.xml. */
    const val ID = "dev.phantom.rust.rust-analyzer"
  }
}
