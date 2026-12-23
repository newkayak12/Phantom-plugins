// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.lang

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
import dev.phantom.rust.lang.RustTokenTypes as T

/** Colors Rust from [RustLexer] alone, before and without rust-analyzer; its semantic tokens are drawn on top. */
class RustSyntaxHighlighter : SyntaxHighlighterBase() {
  override fun getHighlightingLexer(): Lexer = RustLexer()

  override fun getTokenHighlights(tokenType: IElementType?): Array<TextAttributesKey> = pack(KEYS[tokenType])

  companion object {
    val KEYWORD = createTextAttributesKey("RUST_KEYWORD", D.KEYWORD)
    val STRING = createTextAttributesKey("RUST_STRING", D.STRING)
    val ESCAPE = createTextAttributesKey("RUST_STRING_ESCAPE", D.VALID_STRING_ESCAPE)
    val CHAR = createTextAttributesKey("RUST_CHAR", D.STRING)
    val LIFETIME = createTextAttributesKey("RUST_LIFETIME", D.LABEL)
    val NUMBER = createTextAttributesKey("RUST_NUMBER", D.NUMBER)
    val LINE_COMMENT = createTextAttributesKey("RUST_LINE_COMMENT", D.LINE_COMMENT)
    val BLOCK_COMMENT = createTextAttributesKey("RUST_BLOCK_COMMENT", D.BLOCK_COMMENT)
    val DOC_COMMENT = createTextAttributesKey("RUST_DOC_COMMENT", D.DOC_COMMENT)
    val ATTRIBUTE = createTextAttributesKey("RUST_ATTRIBUTE", D.METADATA)
    val MACRO = createTextAttributesKey("RUST_MACRO", D.STATIC_METHOD)
    val IDENTIFIER = createTextAttributesKey("RUST_IDENTIFIER", D.IDENTIFIER)
    val OPERATOR = createTextAttributesKey("RUST_OPERATOR", D.OPERATION_SIGN)
    val PARENTHESES = createTextAttributesKey("RUST_PARENTHESES", D.PARENTHESES)
    val BRACES = createTextAttributesKey("RUST_BRACES", D.BRACES)
    val BRACKETS = createTextAttributesKey("RUST_BRACKETS", D.BRACKETS)
    val COMMA = createTextAttributesKey("RUST_COMMA", D.COMMA)
    val SEMICOLON = createTextAttributesKey("RUST_SEMICOLON", D.SEMICOLON)
    val DOT = createTextAttributesKey("RUST_DOT", D.DOT)
    val BAD_CHARACTER = createTextAttributesKey("RUST_BAD_CHARACTER", HighlighterColors.BAD_CHARACTER)

    private val KEYS: Map<IElementType, TextAttributesKey> = mapOf(
      T.KEYWORD to KEYWORD, T.STRING to STRING, T.STRING_ESCAPE to ESCAPE, T.CHAR to CHAR, T.LIFETIME to LIFETIME,
      T.NUMBER to NUMBER, T.LINE_COMMENT to LINE_COMMENT, T.BLOCK_COMMENT to BLOCK_COMMENT, T.DOC_COMMENT to DOC_COMMENT,
      T.ATTRIBUTE to ATTRIBUTE, T.MACRO to MACRO, T.IDENTIFIER to IDENTIFIER, T.OPERATOR to OPERATOR, T.COLON to OPERATOR,
      T.LPAREN to PARENTHESES, T.RPAREN to PARENTHESES, T.LBRACE to BRACES, T.RBRACE to BRACES, T.LBRACKET to BRACKETS,
      T.RBRACKET to BRACKETS, T.COMMA to COMMA, T.SEMICOLON to SEMICOLON, T.DOT to DOT, T.BAD_CHARACTER to BAD_CHARACTER,
    )
  }
}

class RustSyntaxHighlighterFactory : SyntaxHighlighterFactory() {
  override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?) = RustSyntaxHighlighter()
}
