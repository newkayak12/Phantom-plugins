// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.preview

import com.intellij.psi.tree.IElementType
import dev.phantom.swift.lang.SwiftLexer
import dev.phantom.swift.lang.SwiftTokenTypes

/**
 * A SwiftUI preview in a Swift file: a `#Preview { ... }` macro ([body] its closure text) or a `PreviewProvider` type
 * ([provider] its name). [offset] is where the gutter icon goes: the `#Preview` directive or the type name; [end] is
 * where the macro's closing brace ends (the type name's end for a provider).
 */
data class SwiftPreview(val offset: Int, val name: String, val body: String?, val provider: String?, val end: Int = offset)

/**
 * Finds previews from the plugin's tokens, as [dev.phantom.swift.run.SwiftTestDeclarations] finds tests: the PSI is flat,
 * and a `#Preview` macro has no symbol SourceKit-LSP could name, so its closure is taken as text and compiled into the
 * preview library ([PreviewSource]).
 */
object SwiftPreviews {
  private class Token(val type: IElementType, val text: String, val start: Int, val end: Int)

  fun find(text: CharSequence): List<SwiftPreview> {
    val tokens = tokens(text)
    val found = mutableListOf<SwiftPreview>()
    var i = 0
    while (i < tokens.size) {
      val token = tokens[i]
      if (token.type == SwiftTokenTypes.DIRECTIVE && token.text == "#Preview") {
        var j = i + 1
        var name: String? = null
        if (tokens.getOrNull(j)?.type == SwiftTokenTypes.LPAREN) {
          val close = matching(tokens, j, SwiftTokenTypes.LPAREN, SwiftTokenTypes.RPAREN)
          // #Preview("Dark") names the preview with a plain string literal as its first argument
          // (the lexer splits a literal into several STRING tokens)
          name = tokens.drop(j + 1).takeWhile { it.type == SwiftTokenTypes.STRING }.joinToString("") { it.text }.trim('"').ifEmpty { null }
          j = close + 1
        }
        if (tokens.getOrNull(j)?.type == SwiftTokenTypes.LBRACE) {
          val close = matching(tokens, j, SwiftTokenTypes.LBRACE, SwiftTokenTypes.RBRACE)
          if (close < tokens.size) {
            val body = text.substring(tokens[j].end, tokens[close].start)
            found += SwiftPreview(token.start, name ?: "Preview ${found.size + 1}", body, null, tokens[close].end)
            i = close
          }
        }
      } else if (token.text == "struct" || token.text == "class") {
        val nameToken = tokens.getOrNull(i + 1)?.takeIf { it.type == SwiftTokenTypes.IDENTIFIER }
        val header = tokens.drop(i + 2).takeWhile { it.type != SwiftTokenTypes.LBRACE && it.type != SwiftTokenTypes.RBRACE }
        if (nameToken != null && header.any { it.text == "PreviewProvider" }) {
          found += SwiftPreview(nameToken.start, nameToken.text, null, nameToken.text, nameToken.end)
        }
      }
      i++
    }
    return found
  }

  // The index of the token closing the one at [open], or tokens.size when the file ends first (still being typed)
  private fun matching(tokens: List<Token>, open: Int, left: IElementType, right: IElementType): Int {
    var depth = 0
    for (k in open until tokens.size) {
      if (tokens[k].type == left) depth++
      if (tokens[k].type == right && --depth == 0) return k
    }
    return tokens.size
  }

  private fun tokens(text: CharSequence): List<Token> {
    val lexer = SwiftLexer()
    lexer.start(text, 0, text.length, 0)
    val tokens = mutableListOf<Token>()
    while (true) {
      val type = lexer.tokenType ?: break
      if (type != SwiftTokenTypes.WHITE_SPACE && type !in SwiftTokenTypes.COMMENTS) {
        tokens += Token(type, text.substring(lexer.tokenStart, lexer.tokenEnd), lexer.tokenStart, lexer.tokenEnd)
      }
      lexer.advance()
    }
    return tokens
  }
}
