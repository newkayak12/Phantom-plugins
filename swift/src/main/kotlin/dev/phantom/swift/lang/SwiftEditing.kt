// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.lang.BracePair
import com.intellij.lang.Commenter
import com.intellij.lang.PairedBraceMatcher
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IElementType

class SwiftCommenter : Commenter {
  override fun getLineCommentPrefix() = "//"

  override fun getBlockCommentPrefix() = "/*"

  override fun getBlockCommentSuffix() = "*/"

  override fun getCommentedBlockCommentPrefix(): String? = null

  override fun getCommentedBlockCommentSuffix(): String? = null
}

class SwiftBraceMatcher : PairedBraceMatcher {
  override fun getPairs() = PAIRS

  override fun isPairedBracesAllowedBeforeType(lbraceType: IElementType, contextType: IElementType?) = true

  override fun getCodeConstructStart(file: PsiFile?, openingBraceOffset: Int) = openingBraceOffset

  private companion object {
    val PAIRS = arrayOf(
      BracePair(SwiftTokenTypes.LBRACE, SwiftTokenTypes.RBRACE, true),
      BracePair(SwiftTokenTypes.LPAREN, SwiftTokenTypes.RPAREN, false),
      BracePair(SwiftTokenTypes.LBRACKET, SwiftTokenTypes.RBRACKET, false),
    )
  }
}
