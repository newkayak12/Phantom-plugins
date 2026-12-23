// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.lang

import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet

class RustTokenType(debugName: String) : IElementType(debugName, RustLanguage)

object RustTokenTypes {
  @JvmField val KEYWORD = RustTokenType("KEYWORD")
  @JvmField val IDENTIFIER = RustTokenType("IDENTIFIER")
  @JvmField val LIFETIME = RustTokenType("LIFETIME")
  @JvmField val NUMBER = RustTokenType("NUMBER")
  @JvmField val STRING = RustTokenType("STRING")
  @JvmField val STRING_ESCAPE = RustTokenType("STRING_ESCAPE")
  @JvmField val CHAR = RustTokenType("CHAR")
  @JvmField val LINE_COMMENT = RustTokenType("LINE_COMMENT")
  @JvmField val BLOCK_COMMENT = RustTokenType("BLOCK_COMMENT")
  @JvmField val DOC_COMMENT = RustTokenType("DOC_COMMENT")
  @JvmField val ATTRIBUTE = RustTokenType("ATTRIBUTE")
  @JvmField val MACRO = RustTokenType("MACRO")
  @JvmField val OPERATOR = RustTokenType("OPERATOR")
  @JvmField val LPAREN = RustTokenType("LPAREN")
  @JvmField val RPAREN = RustTokenType("RPAREN")
  @JvmField val LBRACE = RustTokenType("LBRACE")
  @JvmField val RBRACE = RustTokenType("RBRACE")
  @JvmField val LBRACKET = RustTokenType("LBRACKET")
  @JvmField val RBRACKET = RustTokenType("RBRACKET")
  @JvmField val COMMA = RustTokenType("COMMA")
  @JvmField val SEMICOLON = RustTokenType("SEMICOLON")
  @JvmField val COLON = RustTokenType("COLON")
  @JvmField val DOT = RustTokenType("DOT")

  val WHITE_SPACE: IElementType = TokenType.WHITE_SPACE
  val BAD_CHARACTER: IElementType = TokenType.BAD_CHARACTER

  val COMMENTS = TokenSet.create(LINE_COMMENT, BLOCK_COMMENT, DOC_COMMENT)
  val STRINGS = TokenSet.create(STRING, CHAR)

  // Strict and reserved keywords of the 2021 edition; weak ones (union, macro_rules) are names in most places
  val KEYWORDS = setOf(
    "as", "async", "await", "break", "const", "continue", "crate", "dyn", "else", "enum", "extern", "false", "fn", "for",
    "if", "impl", "in", "let", "loop", "match", "mod", "move", "mut", "pub", "ref", "return", "self", "Self", "static",
    "struct", "super", "trait", "true", "type", "unsafe", "use", "where", "while", "abstract", "become", "box", "do",
    "final", "macro", "override", "priv", "try", "typeof", "unsized", "virtual", "yield",
  )
}
