// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.lang

import com.intellij.lexer.Lexer
import com.intellij.testFramework.LexerTestCase

class RustLexerTest : LexerTestCase() {
  override fun createLexer(): Lexer = RustLexer()

  override fun getDirPath(): String = ""

  private fun tokens(text: String): String {
    val lexer = createLexer()
    lexer.start(text)
    return buildString {
      while (lexer.tokenType != null) {
        if (lexer.tokenType != RustTokenTypes.WHITE_SPACE) append(lexer.tokenType).append(" '").append(lexer.tokenText).append("'\n")
        lexer.advance()
      }
    }.trim()
  }

  private fun check(text: String, expected: String) {
    assertEquals(expected.trimIndent(), tokens(text))
    checkCorrectRestart(text)
  }

  fun testKeywordsIdentifiersAndMacros() = check(
    "pub fn main() { println!(x); macro_rules! m {} a!=b }",
    """
    KEYWORD 'pub'
    KEYWORD 'fn'
    IDENTIFIER 'main'
    LPAREN '('
    RPAREN ')'
    LBRACE '{'
    MACRO 'println!'
    LPAREN '('
    IDENTIFIER 'x'
    RPAREN ')'
    SEMICOLON ';'
    MACRO 'macro_rules!'
    IDENTIFIER 'm'
    LBRACE '{'
    RBRACE '}'
    IDENTIFIER 'a'
    OPERATOR '!='
    IDENTIFIER 'b'
    RBRACE '}'
    """,
  )

  fun testStringsWithEscapesAndPrefixes() = check(
    "\"a\\n\\u{1F600}\" b\"x\\x7F\" c\"z\"",
    """
    STRING '"'
    STRING 'a'
    STRING_ESCAPE '\n'
    STRING_ESCAPE '\u{1F600}'
    STRING '"'
    STRING 'b"'
    STRING 'x'
    STRING_ESCAPE '\x7F'
    STRING '"'
    STRING 'c"'
    STRING 'z'
    STRING '"'
    """,
  )

  // A raw string has no escapes and ends only at a quote followed by as many hashes as it opened with
  fun testRawStrings() = check(
    "r\"a\\b\" r#\"say \"hi\"\"# br##\"x\"#y\"## r#match",
    """
    STRING 'r"a\b"'
    STRING 'r#"say "hi""#'
    STRING 'br##"x"#y"##'
    IDENTIFIER 'r#match'
    """,
  )

  fun testMultiLineStringRestarts() = check(
    "let s = \"one\\\n    two\nthree\";",
    """
    KEYWORD 'let'
    IDENTIFIER 's'
    OPERATOR '='
    STRING '"'
    STRING 'one'
    STRING_ESCAPE '\
        '
    STRING 'two
    three'
    STRING '"'
    SEMICOLON ';'
    """,
  )

  fun testCharsLifetimesAndLabels() = check(
    "fn f<'a>(x: &'a str) -> char { 'outer: loop {} 'x'; '\\n'; '\\''; b'y'; '😀' }",
    """
    KEYWORD 'fn'
    IDENTIFIER 'f'
    OPERATOR '<'
    LIFETIME ''a'
    OPERATOR '>'
    LPAREN '('
    IDENTIFIER 'x'
    COLON ':'
    OPERATOR '&'
    LIFETIME ''a'
    IDENTIFIER 'str'
    RPAREN ')'
    OPERATOR '->'
    IDENTIFIER 'char'
    LBRACE '{'
    LIFETIME ''outer'
    COLON ':'
    KEYWORD 'loop'
    LBRACE '{'
    RBRACE '}'
    CHAR ''x''
    SEMICOLON ';'
    CHAR ''\n''
    SEMICOLON ';'
    CHAR ''\'''
    SEMICOLON ';'
    CHAR 'b'y''
    SEMICOLON ';'
    CHAR ''😀''
    RBRACE '}'
    """,
  )

  fun testCommentsNestAndDocComments() = check(
    "/* a /* b */ c */ // line\n/// doc\n//! inner\n//// not doc\n/** block doc */ /*! inner */ /**/",
    """
    BLOCK_COMMENT '/* a /* b */ c */'
    LINE_COMMENT '// line'
    DOC_COMMENT '/// doc'
    DOC_COMMENT '//! inner'
    LINE_COMMENT '//// not doc'
    DOC_COMMENT '/** block doc */'
    DOC_COMMENT '/*! inner */'
    BLOCK_COMMENT '/**/'
    """,
  )

  fun testNumbers() = check(
    "0xFF_u8 0b1010 0o77 1_000 2.5e-3f64 10u32 1. 0..10 1.max(2)",
    """
    NUMBER '0xFF_u8'
    NUMBER '0b1010'
    NUMBER '0o77'
    NUMBER '1_000'
    NUMBER '2.5e-3f64'
    NUMBER '10u32'
    NUMBER '1.'
    NUMBER '0'
    OPERATOR '..'
    NUMBER '10'
    NUMBER '1'
    DOT '.'
    IDENTIFIER 'max'
    LPAREN '('
    NUMBER '2'
    RPAREN ')'
    """,
  )

  fun testQuoteInterpolationIsNoBadCharacter() = check(
    "#name #(#f),* &#ty",
    """
    OPERATOR '#'
    IDENTIFIER 'name'
    OPERATOR '#'
    LPAREN '('
    OPERATOR '#'
    IDENTIFIER 'f'
    RPAREN ')'
    COMMA ','
    OPERATOR '*'
    OPERATOR '&'
    OPERATOR '#'
    IDENTIFIER 'ty'
    """,
  )

  // A quote in a char, a raw string or a comment opens no string that would run past the attribute
  fun testAttributesWithQuotesAndBracketsInLiterals() = check(
    "#[a('\"')]\n#[b = r#\"say \"hi ]\"#]\n#[c(\n  // 5\" ]\n  d)]\nfn",
    """
    ATTRIBUTE '#[a('"')]'
    ATTRIBUTE '#[b = r#"say "hi ]"#]'
    ATTRIBUTE '#[c(
      // 5" ]
      d)]'
    KEYWORD 'fn'
    """,
  )

  fun testAttributesAreOneToken() = check(
    "#![allow(dead_code)]\n#[cfg(test)]\n#[doc = \"a ] b\"]\nmod tests {}",
    """
    ATTRIBUTE '#![allow(dead_code)]'
    ATTRIBUTE '#[cfg(test)]'
    ATTRIBUTE '#[doc = "a ] b"]'
    KEYWORD 'mod'
    IDENTIFIER 'tests'
    LBRACE '{'
    RBRACE '}'
    """,
  )
}
