// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet

class SwiftTokenType(debugName: String) : IElementType(debugName, SwiftLanguage)

object SwiftTokenTypes {
  @JvmField val KEYWORD = SwiftTokenType("KEYWORD")
  @JvmField val CONTEXTUAL_KEYWORD = SwiftTokenType("CONTEXTUAL_KEYWORD")
  @JvmField val IDENTIFIER = SwiftTokenType("IDENTIFIER")
  @JvmField val NUMBER = SwiftTokenType("NUMBER")
  @JvmField val STRING = SwiftTokenType("STRING")
  @JvmField val STRING_ESCAPE = SwiftTokenType("STRING_ESCAPE")
  @JvmField val INTERPOLATION_START = SwiftTokenType("INTERPOLATION_START")
  @JvmField val INTERPOLATION_END = SwiftTokenType("INTERPOLATION_END")
  @JvmField val LINE_COMMENT = SwiftTokenType("LINE_COMMENT")
  @JvmField val BLOCK_COMMENT = SwiftTokenType("BLOCK_COMMENT")
  @JvmField val DOC_COMMENT = SwiftTokenType("DOC_COMMENT")
  @JvmField val ATTRIBUTE = SwiftTokenType("ATTRIBUTE")
  @JvmField val DIRECTIVE = SwiftTokenType("DIRECTIVE")
  @JvmField val OPERATOR = SwiftTokenType("OPERATOR")
  @JvmField val LPAREN = SwiftTokenType("LPAREN")
  @JvmField val RPAREN = SwiftTokenType("RPAREN")
  @JvmField val LBRACE = SwiftTokenType("LBRACE")
  @JvmField val RBRACE = SwiftTokenType("RBRACE")
  @JvmField val LBRACKET = SwiftTokenType("LBRACKET")
  @JvmField val RBRACKET = SwiftTokenType("RBRACKET")
  @JvmField val COMMA = SwiftTokenType("COMMA")
  @JvmField val SEMICOLON = SwiftTokenType("SEMICOLON")
  @JvmField val COLON = SwiftTokenType("COLON")
  @JvmField val DOT = SwiftTokenType("DOT")

  val WHITE_SPACE: IElementType = TokenType.WHITE_SPACE
  val BAD_CHARACTER: IElementType = TokenType.BAD_CHARACTER

  val COMMENTS = TokenSet.create(LINE_COMMENT, BLOCK_COMMENT, DOC_COMMENT)
  val STRINGS = TokenSet.create(STRING)

  val KEYWORDS = setOf(
    "associatedtype", "borrowing", "class", "consuming", "deinit", "enum", "extension", "fileprivate", "func", "import",
    "init", "inout", "internal", "let", "nonisolated", "open", "operator", "package", "private", "precedencegroup",
    "protocol", "public", "rethrows", "static", "struct", "subscript", "typealias", "var", "break", "case", "catch",
    "continue", "default", "defer", "do", "else", "fallthrough", "for", "guard", "if", "in", "repeat", "return", "throw",
    "switch", "where", "while", "Any", "as", "await", "false", "is", "nil", "self", "Self", "super", "throws", "true",
    "try", "_",
  )

  // Keywords only in some positions; they can also be names (`var set = 1`), but are colored like keywords.
  val CONTEXTUAL_KEYWORDS = setOf(
    "actor", "any", "associativity", "async", "convenience", "didSet", "dynamic", "final", "get", "indirect", "infix",
    "isolated", "lazy", "left", "macro", "mutating", "none", "nonmutating", "optional", "override", "postfix",
    "precedence", "prefix", "Protocol", "required", "right", "set", "some", "Type", "unowned", "weak", "willSet",
    "each", "consume", "copy", "discard", "sending",
  )
}
