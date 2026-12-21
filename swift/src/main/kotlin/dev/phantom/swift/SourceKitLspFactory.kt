// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.redhat.devtools.lsp4ij.LanguageServerEnablementSupport
import com.redhat.devtools.lsp4ij.LanguageServerFactory
import com.redhat.devtools.lsp4ij.server.CannotStartServerException
import com.redhat.devtools.lsp4ij.server.OSProcessStreamConnectionProvider
import com.redhat.devtools.lsp4ij.server.StreamConnectionProvider

/** Starts the toolchain's sourcekit-lsp in the project's directory, only in a Swift project (see [SwiftProjects]). */
class SourceKitLspFactory : LanguageServerFactory, LanguageServerEnablementSupport {
  override fun createConnectionProvider(project: Project): StreamConnectionProvider {
    val server = SwiftToolchain.find("sourcekit-lsp") ?: throw CannotStartServerException(SwiftBundle.message("lsp.notFound"), null)
    val commandLine = GeneralCommandLine(server.path).withWorkingDirectory(project.guessProjectDir()?.toNioPath())
    return OSProcessStreamConnectionProvider(commandLine)
  }

  override fun isEnabled(project: Project): Boolean = SwiftProjects.isSwiftProject(project)

  // LSP4IJ's own settings switch the server off; there is nothing for the plugin to keep
  override fun setEnabled(enabled: Boolean, project: Project) = Unit
}
