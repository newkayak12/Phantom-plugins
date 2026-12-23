// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.lang

import com.intellij.lang.BracePair
import com.intellij.lang.Commenter
import com.intellij.lang.PairedBraceMatcher
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IElementType

class RustCommenter : Commenter {
  override fun getLineCommentPrefix() = "//"

  override fun getBlockCommentPrefix() = "/*"

  override fun getBlockCommentSuffix() = "*/"

  override fun getCommentedBlockCommentPrefix(): String? = null

  override fun getCommentedBlockCommentSuffix(): String? = null
}

class RustBraceMatcher : PairedBraceMatcher {
  override fun getPairs() = PAIRS

  override fun isPairedBracesAllowedBeforeType(lbraceType: IElementType, contextType: IElementType?) = true

  override fun getCodeConstructStart(file: PsiFile?, openingBraceOffset: Int) = openingBraceOffset

  private companion object {
    val PAIRS = arrayOf(
      BracePair(RustTokenTypes.LBRACE, RustTokenTypes.RBRACE, true),
      BracePair(RustTokenTypes.LPAREN, RustTokenTypes.RPAREN, false),
      BracePair(RustTokenTypes.LBRACKET, RustTokenTypes.RBRACKET, false),
    )
  }
}
