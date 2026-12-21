// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.lexer.LexerBase
import com.intellij.psi.tree.IElementType
import dev.phantom.swift.lang.SwiftTokenTypes as T

/**
 * Hand-written Swift lexer for highlighting. Strings with interpolation nest (`"a \(f("b"))"`), so the state is a
 * stack of open strings, one byte each, newest in the low byte: bit 7 marks an entry, bit 6 a multi-line string,
 * bits 3-5 the raw-string `#` count and bits 0-2 the parenthesis depth inside an interpolation (0: in the string
 * text). Four strings deep fit an Int; deeper ones are lexed as code. Block comments nest and are one token.
 */
class SwiftLexer : LexerBase() {
  private var buffer: CharSequence = ""
  private var end = 0
  private var stack = 0
  private var tokenStart = 0
  private var tokenEnd = 0
  private var tokenState = 0
  private var tokenType: IElementType? = null

  override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
    this.buffer = buffer
    end = endOffset
    stack = initialState
    tokenEnd = startOffset
    advance()
  }

  override fun getState(): Int = tokenState

  override fun getTokenType(): IElementType? = tokenType

  override fun getTokenStart(): Int = tokenStart

  override fun getTokenEnd(): Int = tokenEnd

  override fun getBufferSequence(): CharSequence = buffer

  override fun getBufferEnd(): Int = end

  override fun advance() {
    tokenStart = tokenEnd
    tokenState = stack
    if (tokenStart >= end) {
      tokenType = null
      return
    }
    val top = stack and 0xFF
    if (top != 0 && top and DEPTH == 0) lexString(top) else lexCode(top)
  }

  private fun at(i: Int): Char = if (i < end) buffer[i] else '\u0000'

  private fun token(type: IElementType, tokenEnd: Int) {
    tokenType = type
    this.tokenEnd = tokenEnd
  }

  private fun hashesAt(i: Int, count: Int): Boolean = (0 until count).all { at(i + it) == '#' }

  private fun closesAt(i: Int, multi: Boolean, hashes: Int): Boolean {
    val quotes = if (multi) 3 else 1
    return (0 until quotes).all { at(i + it) == '"' } && hashesAt(i + quotes, hashes)
  }

  private fun lexString(top: Int) {
    val multi = top and MULTI != 0
    val hashes = (top shr 3) and 7
    val p = tokenStart
    val c = buffer[p]
    if (c == '\\' && hashesAt(p + 1, hashes) && p + 1 + hashes < end) {
      val q = p + 1 + hashes
      if (buffer[q] == '(') {
        stack = (stack and 0xFF.inv()) or top or 1
        return token(T.INTERPOLATION_START, q + 1)
      }
      var e = q + 1
      if (buffer[q] == 'u' && at(e) == '{') {
        while (e < end && buffer[e] != '}' && buffer[e] != '"' && buffer[e] != '\n') e++
        if (at(e) == '}') e++
      }
      return token(T.STRING_ESCAPE, e)
    }
    if (closesAt(p, multi, hashes)) {
      stack = stack ushr 8
      return token(T.STRING, p + (if (multi) 3 else 1) + hashes)
    }
    if (!multi && (c == '\n' || c == '\r')) {
      // An unterminated single-line string ends at the line end.
      stack = stack ushr 8
      return lexCode(stack and 0xFF)
    }
    var e = p + 1
    while (e < end) {
      val ch = buffer[e]
      if (ch == '\\' && hashesAt(e + 1, hashes)) break
      if (ch == '"' && closesAt(e, multi, hashes)) {
        stack = stack ushr 8
        return token(T.STRING, e + (if (multi) 3 else 1) + hashes)
      }
      if (!multi && (ch == '\n' || ch == '\r')) break
      e++
    }
    token(T.STRING, e)
  }

  private fun lexCode(top: Int) {
    val p = tokenStart
    val c = buffer[p]
    when {
      c.isWhitespace() -> {
        var e = p + 1
        while (e < end && buffer[e].isWhitespace()) e++
        token(T.WHITE_SPACE, e)
      }
      c == '/' && at(p + 1) == '/' -> {
        var e = p + 2
        while (e < end && buffer[e] != '\n' && buffer[e] != '\r') e++
        token(if (at(p + 2) == '/' && at(p + 3) != '/') T.DOC_COMMENT else T.LINE_COMMENT, e)
      }
      c == '/' && at(p + 1) == '*' -> lexBlockComment(p)
      c == '"' || c == '#' && run(p, '#').let { at(it) == '"' } -> openString(p)
      c == '#' && isIdentifierStart(at(p + 1)) -> token(T.DIRECTIVE, identifierEnd(p + 1))
      c == '@' && isIdentifierStart(at(p + 1)) -> token(T.ATTRIBUTE, identifierEnd(p + 1))
      c == '`' -> {
        var e = p + 1
        while (e < end && buffer[e] != '`' && buffer[e] != '\n') e++
        token(T.IDENTIFIER, if (at(e) == '`') e + 1 else e)
      }
      c == '$' && at(p + 1).isDigit() -> token(T.IDENTIFIER, run(p + 1) { it.isDigit() })
      isIdentifierStart(c) || c == '$' -> {
        val e = identifierEnd(p)
        val word = buffer.subSequence(p, e).toString()
        val type = when (word) {
          in T.KEYWORDS -> T.KEYWORD
          in T.CONTEXTUAL_KEYWORDS -> T.CONTEXTUAL_KEYWORD
          else -> T.IDENTIFIER
        }
        token(type, e)
      }
      c.isDigit() -> token(T.NUMBER, numberEnd(p))
      c == '(' -> {
        if (top != 0) stack = (stack and 0xFF.inv()) or (top and DEPTH.inv()) or minOf((top and DEPTH) + 1, DEPTH)
        token(T.LPAREN, p + 1)
      }
      c == ')' -> {
        if (top != 0) {
          val depth = (top and DEPTH) - 1
          stack = (stack and 0xFF.inv()) or (top and DEPTH.inv()) or depth
          if (depth == 0) return token(T.INTERPOLATION_END, p + 1)
        }
        token(T.RPAREN, p + 1)
      }
      c == '{' -> token(T.LBRACE, p + 1)
      c == '}' -> token(T.RBRACE, p + 1)
      c == '[' -> token(T.LBRACKET, p + 1)
      c == ']' -> token(T.RBRACKET, p + 1)
      c == ',' -> token(T.COMMA, p + 1)
      c == ';' -> token(T.SEMICOLON, p + 1)
      c == ':' -> token(T.COLON, p + 1)
      c == '.' && !isOperator(at(p + 1)) -> token(T.DOT, p + 1)
      isOperator(c) -> token(T.OPERATOR, operatorEnd(p))
      else -> token(T.BAD_CHARACTER, p + 1)
    }
  }

  private fun openString(p: Int) {
    val quote = run(p, '#')
    val hashes = minOf(quote - p, 7)
    val multi = at(quote + 1) == '"' && at(quote + 2) == '"'
    // Deeper nesting than the state can hold stays code; it only loses the coloring of the innermost string.
    if (stack ushr 24 == 0) stack = (stack shl 8) or ENTRY or (if (multi) MULTI else 0) or (hashes shl 3)
    token(T.STRING, quote + if (multi) 3 else 1)
  }

  private fun lexBlockComment(p: Int) {
    var depth = 0
    var e = p
    while (e < end) {
      if (buffer[e] == '/' && at(e + 1) == '*') {
        depth++
        e += 2
      } else if (buffer[e] == '*' && at(e + 1) == '/') {
        depth--
        e += 2
        if (depth == 0) break
      } else {
        e++
      }
    }
    val doc = at(p + 2) == '*' && at(p + 3) != '*' && at(p + 3) != '/'
    token(if (doc) T.DOC_COMMENT else T.BLOCK_COMMENT, e)
  }

  private fun operatorEnd(p: Int): Int {
    var e = p + 1
    // A comment start ends an operator: `a+//c` is `+` then a comment.
    while (e < end && isOperator(buffer[e]) && !(buffer[e] == '/' && (at(e + 1) == '/' || at(e + 1) == '*'))) e++
    return e
  }

  private fun numberEnd(p: Int): Int {
    val radix = if (buffer[p] == '0') at(p + 1) else ' '
    if (radix == 'x' || radix == 'b' || radix == 'o') {
      var e = run(p + 2) { it.isLetterOrDigit() || it == '_' }
      // Hexadecimal floats: 0x1.8p3
      if (radix == 'x' && at(e) == '.' && isHexDigit(at(e + 1))) e = run(e + 1) { isHexDigit(it) || it == '_' }
      if (radix == 'x' && (at(e) == 'p' || at(e) == 'P')) e = exponentEnd(e)
      return e
    }
    var e = run(p) { it.isDigit() || it == '_' }
    if (at(e) == '.' && at(e + 1).isDigit()) e = run(e + 1) { it.isDigit() || it == '_' }
    if (at(e) == 'e' || at(e) == 'E') e = exponentEnd(e)
    return e
  }

  private fun exponentEnd(e: Int): Int {
    var i = e + 1
    if (at(i) == '+' || at(i) == '-') i++
    return if (at(i).isDigit()) run(i) { it.isDigit() || it == '_' } else e
  }

  private fun identifierEnd(p: Int): Int = run(p + 1) { isIdentifierPart(it) }

  private fun run(p: Int, c: Char): Int = run(p) { it == c }

  private inline fun run(p: Int, accept: (Char) -> Boolean): Int {
    var e = p
    while (e < end && accept(buffer[e])) e++
    return e
  }

  private companion object {
    const val ENTRY = 0x80
    const val MULTI = 0x40
    const val DEPTH = 0x07

    fun isIdentifierStart(c: Char): Boolean = c == '_' || Character.isLetter(c)

    fun isIdentifierPart(c: Char): Boolean = c == '_' || Character.isLetterOrDigit(c)

    fun isOperator(c: Char): Boolean = c in "/=-+!*%<>&|^~?."

    fun isHexDigit(c: Char): Boolean = c.isDigit() || c in 'a'..'f' || c in 'A'..'F'
  }
}
