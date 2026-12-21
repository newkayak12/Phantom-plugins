// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.lexer.Lexer
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors as D
import com.intellij.openapi.editor.HighlighterColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.editor.colors.TextAttributesKey.createTextAttributesKey
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.tree.IElementType
import dev.phantom.swift.lang.SwiftTokenTypes as T

/** Colors Swift from [SwiftLexer] alone, before and without SourceKit-LSP; its semantic tokens are drawn on top. */
class SwiftSyntaxHighlighter : SyntaxHighlighterBase() {
  override fun getHighlightingLexer(): Lexer = SwiftLexer()

  override fun getTokenHighlights(tokenType: IElementType?): Array<TextAttributesKey> = pack(KEYS[tokenType])

  companion object {
    val KEYWORD = createTextAttributesKey("SWIFT_KEYWORD", D.KEYWORD)
    val STRING = createTextAttributesKey("SWIFT_STRING", D.STRING)
    val ESCAPE = createTextAttributesKey("SWIFT_STRING_ESCAPE", D.VALID_STRING_ESCAPE)
    val INTERPOLATION = createTextAttributesKey("SWIFT_INTERPOLATION", D.TEMPLATE_LANGUAGE_COLOR)
    val NUMBER = createTextAttributesKey("SWIFT_NUMBER", D.NUMBER)
    val LINE_COMMENT = createTextAttributesKey("SWIFT_LINE_COMMENT", D.LINE_COMMENT)
    val BLOCK_COMMENT = createTextAttributesKey("SWIFT_BLOCK_COMMENT", D.BLOCK_COMMENT)
    val DOC_COMMENT = createTextAttributesKey("SWIFT_DOC_COMMENT", D.DOC_COMMENT)
    val ATTRIBUTE = createTextAttributesKey("SWIFT_ATTRIBUTE", D.METADATA)
    val DIRECTIVE = createTextAttributesKey("SWIFT_DIRECTIVE", D.PREDEFINED_SYMBOL)
    val IDENTIFIER = createTextAttributesKey("SWIFT_IDENTIFIER", D.IDENTIFIER)
    val OPERATOR = createTextAttributesKey("SWIFT_OPERATOR", D.OPERATION_SIGN)
    val PARENTHESES = createTextAttributesKey("SWIFT_PARENTHESES", D.PARENTHESES)
    val BRACES = createTextAttributesKey("SWIFT_BRACES", D.BRACES)
    val BRACKETS = createTextAttributesKey("SWIFT_BRACKETS", D.BRACKETS)
    val COMMA = createTextAttributesKey("SWIFT_COMMA", D.COMMA)
    val SEMICOLON = createTextAttributesKey("SWIFT_SEMICOLON", D.SEMICOLON)
    val DOT = createTextAttributesKey("SWIFT_DOT", D.DOT)
    val BAD_CHARACTER = createTextAttributesKey("SWIFT_BAD_CHARACTER", HighlighterColors.BAD_CHARACTER)

    private val KEYS: Map<IElementType, TextAttributesKey> = mapOf(
      T.KEYWORD to KEYWORD, T.CONTEXTUAL_KEYWORD to KEYWORD, T.STRING to STRING, T.STRING_ESCAPE to ESCAPE,
      T.INTERPOLATION_START to INTERPOLATION, T.INTERPOLATION_END to INTERPOLATION, T.NUMBER to NUMBER,
      T.LINE_COMMENT to LINE_COMMENT, T.BLOCK_COMMENT to BLOCK_COMMENT, T.DOC_COMMENT to DOC_COMMENT,
      T.ATTRIBUTE to ATTRIBUTE, T.DIRECTIVE to DIRECTIVE, T.IDENTIFIER to IDENTIFIER, T.OPERATOR to OPERATOR,
      T.LPAREN to PARENTHESES, T.RPAREN to PARENTHESES, T.LBRACE to BRACES, T.RBRACE to BRACES, T.LBRACKET to BRACKETS,
      T.RBRACKET to BRACKETS, T.COMMA to COMMA, T.SEMICOLON to SEMICOLON, T.COLON to OPERATOR, T.DOT to DOT,
      T.BAD_CHARACTER to BAD_CHARACTER,
    )
  }
}

class SwiftSyntaxHighlighterFactory : SyntaxHighlighterFactory() {
  override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?) = SwiftSyntaxHighlighter()
}
