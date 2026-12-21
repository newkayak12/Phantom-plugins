// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.lexer.Lexer
import com.intellij.testFramework.LexerTestCase

private const val TQ = "\"\"\""

class SwiftLexerTest : LexerTestCase() {
  override fun createLexer(): Lexer = SwiftLexer()

  override fun getDirPath(): String = ""

  private fun tokens(text: String): String {
    val lexer = createLexer()
    lexer.start(text)
    return buildString {
      while (lexer.tokenType != null) {
        if (lexer.tokenType != SwiftTokenTypes.WHITE_SPACE) append(lexer.tokenType).append(" '").append(lexer.tokenText).append("'\n")
        lexer.advance()
      }
    }.trim()
  }

  private fun check(text: String, expected: String) {
    assertEquals(expected.trimIndent(), tokens(text))
    checkCorrectRestart(text)
  }

  fun testKeywordsAndContextualKeywords() = check(
    "public final class A { lazy var set = nil }",
    """
    KEYWORD 'public'
    CONTEXTUAL_KEYWORD 'final'
    KEYWORD 'class'
    IDENTIFIER 'A'
    LBRACE '{'
    CONTEXTUAL_KEYWORD 'lazy'
    KEYWORD 'var'
    CONTEXTUAL_KEYWORD 'set'
    OPERATOR '='
    KEYWORD 'nil'
    RBRACE '}'
    """,
  )

  fun testStringWithEscapeAndNestedInterpolation() = check(
    "\"a\\n\\(f(\"b\\(x)\"))c\"",
    """
    STRING '"'
    STRING 'a'
    STRING_ESCAPE '\n'
    INTERPOLATION_START '\('
    IDENTIFIER 'f'
    LPAREN '('
    STRING '"'
    STRING 'b'
    INTERPOLATION_START '\('
    IDENTIFIER 'x'
    INTERPOLATION_END ')'
    STRING '"'
    RPAREN ')'
    INTERPOLATION_END ')'
    STRING 'c"'
    """,
  )

  fun testMultiLineString() = check(
    "let s = $TQ\n  one \"quoted\"\n  \\(n)\n  $TQ\nx",
    """
    KEYWORD 'let'
    IDENTIFIER 's'
    OPERATOR '='
    STRING '${TQ}'
    STRING '
      one "quoted"
      '
    INTERPOLATION_START '\('
    IDENTIFIER 'n'
    INTERPOLATION_END ')'
    STRING '
      ${TQ}'
    IDENTIFIER 'x'
    """,
  )

  fun testRawString() = check(
    "#\"a\\d\"b\\#(x)\"# y",
    """
    STRING '#"'
    STRING 'a\d"b'
    INTERPOLATION_START '\#('
    IDENTIFIER 'x'
    INTERPOLATION_END ')'
    STRING '"#'
    IDENTIFIER 'y'
    """,
  )

  fun testUnterminatedStringEndsAtLineEnd() = check(
    "\"abc\nlet",
    """
    STRING '"'
    STRING 'abc'
    KEYWORD 'let'
    """,
  )

  fun testComments() = check(
    "// a\n/// doc\n/* x /* nested */ y */ z /** doc */",
    """
    LINE_COMMENT '// a'
    DOC_COMMENT '/// doc'
    BLOCK_COMMENT '/* x /* nested */ y */'
    IDENTIFIER 'z'
    DOC_COMMENT '/** doc */'
    """,
  )

  fun testNumbers() = check(
    "1_000 3.14 2e-3 0xFF 0x1.8p3 0b1010 0o17 1.max",
    """
    NUMBER '1_000'
    NUMBER '3.14'
    NUMBER '2e-3'
    NUMBER '0xFF'
    NUMBER '0x1.8p3'
    NUMBER '0b1010'
    NUMBER '0o17'
    NUMBER '1'
    DOT '.'
    IDENTIFIER 'max'
    """,
  )

  fun testAttributesDirectivesAndOperators() = check(
    "@MainActor #if os(iOS) a ?? b...c `class` \$0 #available",
    """
    ATTRIBUTE '@MainActor'
    DIRECTIVE '#if'
    IDENTIFIER 'os'
    LPAREN '('
    IDENTIFIER 'iOS'
    RPAREN ')'
    IDENTIFIER 'a'
    OPERATOR '??'
    IDENTIFIER 'b'
    OPERATOR '...'
    IDENTIFIER 'c'
    IDENTIFIER '`class`'
    IDENTIFIER '$0'
    DIRECTIVE '#available'
    """,
  )
}
