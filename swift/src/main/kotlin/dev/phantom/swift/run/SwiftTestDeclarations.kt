// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import dev.phantom.swift.lang.SwiftFile
import dev.phantom.swift.lang.SwiftLexer
import dev.phantom.swift.lang.SwiftTokenTypes
import dev.phantom.swift.xcode.XcodeBuildServer

/**
 * A test declared in a Swift file: an XCTestCase subclass ([test] null) or one of its test... methods, or a
 * swift-testing @Test function ([test] with "()", [suite] the enclosing type if any).
 */
data class SwiftTestDeclaration(val suite: String?, val test: String?, val swiftTesting: Boolean) {
  val displayName: String get() = listOfNotNull(suite, test).joinToString(".")

  /** swift test --filter, a regular expression over "Module.Suite/test". */
  val swiftPmFilter: String get() = listOfNotNull(suite, test?.replace("(", "\\(")?.replace(")", "\\)")).joinToString("/")

  /** xcodebuild -only-testing:<target>/<suite>/<test>. */
  fun onlyTesting(target: String): String = listOfNotNull(target, suite, test).joinToString("/")
}

/**
 * Finds tests from the plugin's tokens: the PSI is flat ([dev.phantom.swift.lang.SwiftParserDefinition]), so types and
 * functions are recognized by their keywords and braces, as Xcode's test diamonds mark them before indexing.
 */
object SwiftTestDeclarations {
  private val TYPE_KEYWORDS = setOf("class", "struct", "extension", "actor", "enum")

  private class Token(val type: com.intellij.psi.tree.IElementType, val text: String, val start: Int)

  private class Type(val name: String, val xcTest: Boolean)

  /** The tests in [text], by the offset of their name. */
  fun find(text: CharSequence): Map<Int, SwiftTestDeclaration> {
    val tokens = tokens(text)
    val found = mutableMapOf<Int, SwiftTestDeclaration>()
    val scopes = ArrayDeque<Type?>()
    var pending: Type? = null
    for ((i, token) in tokens.withIndex()) {
      val next = tokens.getOrNull(i + 1)?.takeIf { it.type == SwiftTokenTypes.IDENTIFIER }
      when {
        token.type == SwiftTokenTypes.LBRACE -> scopes.addLast(pending).also { pending = null }
        token.type == SwiftTokenTypes.RBRACE -> scopes.removeLastOrNull()
        next == null -> Unit
        token.text in TYPE_KEYWORDS -> {
          val header = tokens.subList(i + 2, tokens.size).takeWhile { it.type != SwiftTokenTypes.LBRACE && it.type != SwiftTokenTypes.RBRACE }
          pending = Type(next.text, header.any { it.text == "XCTestCase" })
          if (token.text == "class" && pending!!.xcTest) found[next.start] = SwiftTestDeclaration(next.text, null, false)
        }
        token.text == "func" -> {
          val owner = scopes.lastOrNull()
          if (owner?.xcTest == true && next.text.startsWith("test")) {
            found[next.start] = SwiftTestDeclaration(owner.name, next.text, false)
          } else if (hasTestAttribute(tokens, i)) {
            found[next.start] = SwiftTestDeclaration(owner?.name, next.text + "()", true)
          }
        }
      }
    }
    return found
  }

  /** The test whose name is [element], from the file's cached token scan. */
  fun at(element: PsiElement): SwiftTestDeclaration? {
    if (element.node?.elementType != SwiftTokenTypes.IDENTIFIER) return null
    val file = element.containingFile as? SwiftFile ?: return null
    val tests = CachedValuesManager.getCachedValue(file) { CachedValueProvider.Result.create(find(file.viewProvider.contents), file) }
    return tests[element.textRange.startOffset]
  }

  /** The closest directory above [file] with Package.swift or an Xcode project; true for a package. */
  fun owner(file: VirtualFile): Pair<VirtualFile, Boolean>? {
    var dir = file.parent
    while (dir != null) {
      if (dir.findChild("Package.swift") != null) return dir to true
      XcodeBuildServer.container(dir)?.let { return it to false }
      dir = dir.parent
    }
    return null
  }

  // Back over modifiers and attributes (with their arguments) before func, looking for @Test
  private fun hasTestAttribute(tokens: List<Token>, func: Int): Boolean {
    var i = func - 1
    while (i >= 0) {
      val token = tokens[i]
      when (token.type) {
        SwiftTokenTypes.ATTRIBUTE -> if (token.text == "@Test") return true
        SwiftTokenTypes.KEYWORD, SwiftTokenTypes.CONTEXTUAL_KEYWORD -> Unit
        SwiftTokenTypes.RPAREN -> {
          var depth = 0
          while (i >= 0) {
            if (tokens[i].type == SwiftTokenTypes.RPAREN) depth++
            if (tokens[i].type == SwiftTokenTypes.LPAREN && --depth == 0) break
            i--
          }
        }
        else -> return false
      }
      i--
    }
    return false
  }

  private fun tokens(text: CharSequence): List<Token> {
    val lexer = SwiftLexer()
    lexer.start(text, 0, text.length, 0)
    val tokens = mutableListOf<Token>()
    while (true) {
      val type = lexer.tokenType ?: break
      if (type != SwiftTokenTypes.WHITE_SPACE && type !in SwiftTokenTypes.COMMENTS) {
        tokens += Token(type, text.substring(lexer.tokenStart, lexer.tokenEnd), lexer.tokenStart)
      }
      lexer.advance()
    }
    return tokens
  }
}
