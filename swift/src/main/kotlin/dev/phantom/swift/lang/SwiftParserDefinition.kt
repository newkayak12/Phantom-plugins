// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.extapi.psi.PsiFileBase
import com.intellij.lang.ASTNode
import com.intellij.lang.ParserDefinition
import com.intellij.lang.PsiParser
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.project.Project
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet
import dev.phantom.swift.SwiftFileType

/**
 * A flat tree of [SwiftLexer] tokens. SourceKit-LSP does the language work through LSP4IJ, which needs no real PSI;
 * the file only needs the Swift language so the commenter and brace matcher apply.
 */
class SwiftParserDefinition : ParserDefinition {
  override fun createLexer(project: Project?) = SwiftLexer()

  override fun createParser(project: Project?) = PsiParser { root, builder ->
    val marker = builder.mark()
    while (!builder.eof()) builder.advanceLexer()
    marker.done(root)
    builder.treeBuilt
  }

  override fun getFileNodeType(): IFileElementType = FILE

  override fun getCommentTokens(): TokenSet = SwiftTokenTypes.COMMENTS

  override fun getStringLiteralElements(): TokenSet = SwiftTokenTypes.STRINGS

  override fun createElement(node: ASTNode): PsiElement = ASTWrapperPsiElement(node)

  override fun createFile(viewProvider: FileViewProvider) = SwiftFile(viewProvider)

  private companion object {
    val FILE = IFileElementType(SwiftLanguage)
  }
}

class SwiftFile(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, SwiftLanguage) {
  override fun getFileType(): FileType = SwiftFileType.INSTANCE
}
