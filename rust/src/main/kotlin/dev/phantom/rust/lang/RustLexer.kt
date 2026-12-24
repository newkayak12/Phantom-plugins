// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.lang

import com.intellij.lexer.LexerBase
import com.intellij.psi.tree.IElementType
import dev.phantom.rust.lang.RustTokenTypes as T

/**
 * Hand-written Rust lexer for highlighting. Only strings with escapes ("...", b"...", c"...") need a state, so their
 * escapes are tokens of their own: [IN_STRING] while inside one. Raw strings, chars, block comments (which nest) and
 * attributes are one token each, also across lines.
 */
class RustLexer : LexerBase() {
  private var buffer: CharSequence = ""
  private var end = 0
  private var state = 0
  private var tokenStart = 0
  private var tokenEnd = 0
  private var tokenState = 0
  private var tokenType: IElementType? = null

  override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
    this.buffer = buffer
    end = endOffset
    state = initialState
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
    tokenState = state
    if (tokenStart >= end) {
      tokenType = null
      return
    }
    if (state == IN_STRING) lexString() else lexCode()
  }

  private fun at(i: Int): Char = if (i < end) buffer[i] else '\u0000'

  private fun token(type: IElementType, tokenEnd: Int) {
    tokenType = type
    this.tokenEnd = minOf(tokenEnd, end)
  }

  private fun lexString() {
    val p = tokenStart
    when (buffer[p]) {
      '\\' -> token(T.STRING_ESCAPE, escapeEnd(p))
      '"' -> {
        state = 0
        token(T.STRING, p + 1)
      }
      else -> token(T.STRING, run(p + 1) { it != '\\' && it != '"' })
    }
  }

  private fun escapeEnd(p: Int): Int = when (at(p + 1)) {
    'x' -> p + 4
    'u' -> if (at(p + 2) == '{') run(p + 3) { it != '}' && it != '"' && it != '\n' }.let { if (at(it) == '}') it + 1 else it } else p + 2
    // A line continuation also skips the next line's indentation
    '\n' -> run(p + 2) { it.isWhitespace() }
    else -> p + 2
  }

  private fun lexCode() {
    val p = tokenStart
    val c = buffer[p]
    when {
      c.isWhitespace() -> token(T.WHITE_SPACE, run(p + 1) { it.isWhitespace() })
      c == '/' && at(p + 1) == '/' -> {
        val e = run(p + 2) { it != '\n' && it != '\r' }
        val doc = at(p + 2) == '/' && at(p + 3) != '/' || at(p + 2) == '!'
        token(if (doc) T.DOC_COMMENT else T.LINE_COMMENT, e)
      }
      c == '/' && at(p + 1) == '*' -> lexBlockComment(p)
      c == '"' -> openString(p + 1)
      (c == 'b' || c == 'c') && at(p + 1) == '"' -> openString(p + 2)
      c == 'r' && isRawStart(p + 1) -> token(T.STRING, rawStringEnd(p + 1))
      (c == 'b' || c == 'c') && at(p + 1) == 'r' && isRawStart(p + 2) -> token(T.STRING, rawStringEnd(p + 2))
      c == 'b' && at(p + 1) == '\'' && charEnd(p + 1) > 0 -> token(T.CHAR, charEnd(p + 1))
      c == '\'' -> lexQuote(p)
      c == '#' && (at(p + 1) == '[' || at(p + 1) == '!' && at(p + 2) == '[') -> token(T.ATTRIBUTE, attributeEnd(p))
      // Interpolation in quote!: #name, #(#fields),*
      c == '#' -> token(T.OPERATOR, p + 1)
      c == 'r' && at(p + 1) == '#' && isIdentifierStart(at(p + 2)) -> token(T.IDENTIFIER, identifierEnd(p + 2))
      isIdentifierStart(c) -> {
        val e = identifierEnd(p)
        val word = buffer.subSequence(p, e).toString()
        when {
          word in T.KEYWORDS -> token(T.KEYWORD, e)
          // A macro call or macro_rules!, but not `a != b` written without spaces
          at(e) == '!' && at(e + 1) != '=' -> token(T.MACRO, e + 1)
          else -> token(T.IDENTIFIER, e)
        }
      }
      c.isDigit() -> token(T.NUMBER, numberEnd(p))
      c == '(' -> token(T.LPAREN, p + 1)
      c == ')' -> token(T.RPAREN, p + 1)
      c == '{' -> token(T.LBRACE, p + 1)
      c == '}' -> token(T.RBRACE, p + 1)
      c == '[' -> token(T.LBRACKET, p + 1)
      c == ']' -> token(T.RBRACKET, p + 1)
      c == ',' -> token(T.COMMA, p + 1)
      c == ';' -> token(T.SEMICOLON, p + 1)
      c == ':' -> token(T.COLON, p + 1)
      c == '.' && at(p + 1) != '.' -> token(T.DOT, p + 1)
      isOperator(c) -> token(T.OPERATOR, operatorEnd(p))
      else -> token(T.BAD_CHARACTER, p + 1)
    }
  }

  private fun openString(contentStart: Int) {
    state = IN_STRING
    token(T.STRING, contentStart)
  }

  private fun isRawStart(i: Int): Boolean = at(i) == '"' || at(i) == '#' && at(run(i) { it == '#' }) == '"'

  /** [p] is at the first `#` or the quote of r#"..."#; the string ends at a quote followed by as many `#`. */
  private fun rawStringEnd(p: Int): Int {
    val quote = run(p) { it == '#' }
    val hashes = quote - p
    var e = quote + 1
    while (e < end) {
      if (buffer[e] == '"' && (1..hashes).all { at(e + it) == '#' }) return e + 1 + hashes
      e++
    }
    return end
  }

  /** The end of a char literal whose opening quote is at [q], or -1 when it is none. */
  private fun charEnd(q: Int): Int {
    if (at(q + 1) == '\\') {
      val e = run(q + 3) { it != '\'' && it != '\n' }
      return if (at(e) == '\'') e + 1 else -1
    }
    if (q + 1 >= end || at(q + 1) == '\n' || at(q + 1) == '\'') return -1
    val length = Character.charCount(Character.codePointAt(buffer, q + 1))
    return if (at(q + 1 + length) == '\'') q + 2 + length else -1
  }

  // 'a' and '\n' are chars, 'a and 'static lifetimes or labels
  private fun lexQuote(p: Int) {
    val charEnd = charEnd(p)
    when {
      charEnd > 0 -> token(T.CHAR, charEnd)
      isIdentifierStart(at(p + 1)) -> token(T.LIFETIME, identifierEnd(p + 1))
      else -> token(T.BAD_CHARACTER, p + 1)
    }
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
    val doc = at(p + 2) == '*' && at(p + 3) != '*' && at(p + 3) != '/' || at(p + 2) == '!'
    token(if (doc) T.DOC_COMMENT else T.BLOCK_COMMENT, e)
  }

  // #[...] and #![...] up to the matching bracket; brackets inside literals and line comments do not count
  private fun attributeEnd(p: Int): Int {
    var depth = 0
    var e = p
    while (e < end) {
      val skipped = literalOrCommentEnd(e)
      when {
        skipped > e -> {
          e = skipped
          continue
        }
        buffer[e] == '[' -> depth++
        buffer[e] == ']' -> if (--depth == 0) return e + 1
      }
      e++
    }
    return end
  }

  /** The end of the string, char or line comment that starts at [p], or [p] when none does. */
  private fun literalOrCommentEnd(p: Int): Int = when (buffer[p]) {
    '"' -> {
      var e = p + 1
      while (e < end && buffer[e] != '"') e += if (buffer[e] == '\\') 2 else 1
      minOf(e + 1, end)
    }
    'r' -> if (!isIdentifierPart(at(p - 1)) && isRawStart(p + 1)) rawStringEnd(p + 1) else p
    '\'' -> maxOf(charEnd(p), p)
    '/' -> if (at(p + 1) == '/') run(p) { it != '\n' } else p
    else -> p
  }

  private fun operatorEnd(p: Int): Int {
    var e = p + 1
    // A comment start ends an operator: `a+//c` is `+` then a comment.
    while (e < end && isOperator(buffer[e]) && !(buffer[e] == '/' && (at(e + 1) == '/' || at(e + 1) == '*'))) e++
    return e
  }

  private fun numberEnd(p: Int): Int {
    val radix = if (buffer[p] == '0') at(p + 1) else ' '
    // 0xFF_u8, 0b1010, 0o77: digits and the type suffix are letters, digits and underscores
    if (radix == 'x' || radix == 'b' || radix == 'o') return run(p + 2) { it.isLetterOrDigit() || it == '_' }
    var e = run(p) { it.isDigit() || it == '_' }
    // 1.5 and 1. are floats; 1..2 is a range and 1.max(2) a method call
    if (at(e) == '.' && at(e + 1) != '.' && !isIdentifierStart(at(e + 1))) e = run(e + 1) { it.isDigit() || it == '_' }
    if (at(e) == 'e' || at(e) == 'E') {
      val sign = if (at(e + 1) == '+' || at(e + 1) == '-') e + 2 else e + 1
      if (at(sign).isDigit()) e = run(sign) { it.isDigit() || it == '_' }
    }
    // Type suffix: 10u32, 2.5f64
    return if (isIdentifierStart(at(e))) identifierEnd(e) else e
  }

  private fun identifierEnd(p: Int): Int = run(p + 1) { isIdentifierPart(it) }

  private inline fun run(p: Int, accept: (Char) -> Boolean): Int {
    var e = p
    while (e < end && accept(buffer[e])) e++
    return e
  }

  private companion object {
    const val IN_STRING = 1

    fun isIdentifierStart(c: Char): Boolean = c == '_' || Character.isLetter(c)

    fun isIdentifierPart(c: Char): Boolean = c == '_' || Character.isLetterOrDigit(c)

    fun isOperator(c: Char): Boolean = c in "/=-+!*%<>&|^~?@$."
  }
}
