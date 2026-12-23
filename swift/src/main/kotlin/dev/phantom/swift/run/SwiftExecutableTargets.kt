// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import dev.phantom.swift.lang.SwiftFile
import dev.phantom.swift.lang.SwiftTokenTypes

/**
 * Where a SwiftPM executable starts: the `@main` attribute, or the first code of a main.swift, in a file under
 * Sources/<target> of a package. The product is taken to be the target's name, as `swift package init --type
 * executable` names it; asking `swift package describe` would run swift for every gutter pass.
 */
object SwiftExecutableTargets {
  data class Target(val packageDirectory: VirtualFile, val name: String)

  fun at(element: PsiElement): Target? {
    if (element.firstChild != null) return null
    val file = element.containingFile as? SwiftFile ?: return null
    val type = element.node?.elementType ?: return null
    val entry = if (type == SwiftTokenTypes.ATTRIBUTE) element.text == "@main" else file.name == "main.swift" && firstCode(file) == element
    if (!entry) return null
    var dir = file.virtualFile?.parent
    while (dir != null) {
      val sources = dir.parent ?: return null
      val packageDirectory = sources.parent
      if (sources.name == "Sources" && packageDirectory?.findChild("Package.swift") != null) return Target(packageDirectory, dir.name)
      dir = sources
    }
    return null
  }

  private fun firstCode(file: SwiftFile): PsiElement? =
    generateSequence(PsiTreeUtil.firstChild(file)) { PsiTreeUtil.nextLeaf(it) }
      .firstOrNull { it.node.elementType != SwiftTokenTypes.WHITE_SPACE && it.node.elementType !in SwiftTokenTypes.COMMENTS }
}
