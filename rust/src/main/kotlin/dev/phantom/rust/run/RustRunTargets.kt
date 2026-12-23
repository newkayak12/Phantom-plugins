// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import dev.phantom.rust.CargoProjects
import dev.phantom.rust.lang.RustFile
import dev.phantom.rust.lang.RustTokenTypes as T

/**
 * What a run icon at a name runs, read from the lexer tokens and the file's place in the package: no cargo call,
 * since the gutter asks for every pass.
 */
object RustRunTargets {
  /** `fn main` of a binary: src/main.rs (named after the package), src/bin/<name>.rs or src/bin/<name>/main.rs. */
  data class Binary(val directory: VirtualFile, val name: String)

  /** A #[test] function or a test module, as the path cargo test filters on (tests::it_works). */
  data class Test(val directory: VirtualFile, val path: String)

  fun binaryAt(element: PsiElement): Binary? {
    if (!isName(element) || element.text != "main" || previousCode(element)?.text != "fn") return null
    val file = element.containingFile?.virtualFile ?: return null
    val parent = file.parent ?: return null
    val crate = when {
      file.name == "main.rs" && parent.name == "src" -> parent.parent
      parent.name == "bin" && parent.parent?.name == "src" -> parent.parent.parent
      file.name == "main.rs" && parent.parent?.name == "bin" && parent.parent.parent?.name == "src" -> parent.parent.parent.parent
      else -> null
    }?.takeIf { it.findChild("Cargo.toml") != null } ?: return null
    val name = when {
      parent.name == "src" -> crate.findChild("Cargo.toml")?.let { CargoProjects.packageName(VfsUtilCore.loadText(it)) } ?: return null
      parent.name == "bin" -> file.nameWithoutExtension
      else -> parent.name
    }
    return Binary(crate, name)
  }

  fun testAt(element: PsiElement): Test? {
    if (!isName(element)) return null
    val keyword = previousCode(element)?.takeIf { it.node.elementType == T.KEYWORD } ?: return null
    val attributes = attributesBefore(keyword)
    val isTest = when (keyword.text) {
      "fn" -> attributes.any(TEST_ATTRIBUTE::matches)
      "mod" -> nextCode(element)?.node?.elementType == T.LBRACE && (element.text == "tests" || attributes.any(CFG_TEST::matches))
      else -> false
    }
    if (!isTest) return null
    val file = element.containingFile?.virtualFile ?: return null
    val crate = CargoProjects.manifestDirectory(file) ?: return null
    return Test(crate, (fileModule(file, crate) + enclosingModules(element) + element.text).joinToString("::"))
  }

  private fun isName(element: PsiElement) =
    element.firstChild == null && element.node?.elementType == T.IDENTIFIER && element.containingFile is RustFile

  private fun isCode(element: PsiElement) = element.node.elementType != T.WHITE_SPACE && element.node.elementType !in T.COMMENTS

  private fun previousCode(element: PsiElement): PsiElement? = generateSequence(PsiTreeUtil.prevLeaf(element)) { PsiTreeUtil.prevLeaf(it) }.firstOrNull(::isCode)

  private fun nextCode(element: PsiElement): PsiElement? = generateSequence(PsiTreeUtil.nextLeaf(element)) { PsiTreeUtil.nextLeaf(it) }.firstOrNull(::isCode)

  // The attributes before `pub(crate) async fn`: modifiers and a visibility's parentheses are skipped
  private fun attributesBefore(keyword: PsiElement): List<String> =
    generateSequence(previousCode(keyword), ::previousCode)
      .takeWhile { it.node.elementType in MODIFIER_TOKENS }
      .filter { it.node.elementType == T.ATTRIBUTE }
      .map { it.text }
      .toList()

  // The module path of a file in its crate: src/a/b.rs and src/a/b/mod.rs are a::b; crate roots, src/bin and tests/ are none
  private fun fileModule(file: VirtualFile, crate: VirtualFile): List<String> {
    val parts = VfsUtilCore.getRelativePath(file, crate)?.removeSuffix(".rs")?.split('/') ?: return emptyList()
    if (parts.first() != "src" || parts.getOrNull(1) == "bin") return emptyList()
    val modules = parts.drop(1)
    return if (modules.lastOrNull() in setOf("lib", "main", "mod")) modules.dropLast(1) else modules
  }

  // The inline `mod name { ... }` blocks around [element], by counting braces from the start of the file
  private fun enclosingModules(element: PsiElement): List<String> {
    val open = ArrayDeque<Pair<String, Int>>()
    var depth = 0
    var afterMod = false
    var pending: String? = null
    var leaf: PsiElement? = PsiTreeUtil.firstChild(element.containingFile)
    while (leaf != null && leaf != element) {
      if (isCode(leaf)) {
        val type = leaf.node.elementType
        when {
          type == T.KEYWORD && leaf.text == "mod" -> afterMod = true
          type == T.IDENTIFIER && afterMod -> {
            pending = leaf.text
            afterMod = false
          }
          type == T.LBRACE -> {
            depth++
            pending?.let { open.addLast(it to depth) }
            pending = null
          }
          type == T.RBRACE -> {
            if (open.lastOrNull()?.second == depth) open.removeLast()
            depth--
          }
          else -> {
            pending = null
            afterMod = false
          }
        }
      }
      leaf = PsiTreeUtil.nextLeaf(leaf)
    }
    return open.map { it.first }
  }

  private val MODIFIER_TOKENS = setOf(T.ATTRIBUTE, T.KEYWORD, T.LPAREN, T.RPAREN, T.STRING)

  // #[test], #[tokio::test], #[tokio::test(flavor = "multi_thread")]; not #[test_case]
  private val TEST_ATTRIBUTE = Regex("""#\[\s*(?:\w+\s*::\s*)*test\b(?!_)[\s\S]*""")
  private val CFG_TEST = Regex("""#\[\s*cfg\s*\(\s*test\s*\)\s*]""")
}
