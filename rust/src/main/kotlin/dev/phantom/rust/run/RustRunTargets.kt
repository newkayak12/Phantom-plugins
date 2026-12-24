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
  /**
   * `fn main` of a binary: a file named by a [[bin]] table's path, src/main.rs (named after the package),
   * src/bin/<name>.rs or src/bin/<name>/main.rs.
   */
  data class Binary(val directory: VirtualFile, val name: String)

  /**
   * A #[test] function or a test module by its path (tests::it_works). cargo test runs every test whose path contains
   * [filter]; [exact] is for a function that is one test, so tests::it_works does not also run tests::it_works_too.
   */
  data class Test(val directory: VirtualFile, val path: String, val filter: String, val exact: Boolean)

  fun binaryAt(element: PsiElement): Binary? {
    if (!isName(element) || element.text != "main" || previousCode(element)?.text != "fn") return null
    val file = element.containingFile?.virtualFile ?: return null
    val crate = CargoProjects.manifestDirectory(file) ?: return null
    val path = VfsUtilCore.getRelativePath(file, crate) ?: return null
    val manifest = crate.findChild("Cargo.toml")?.let(VfsUtilCore::loadText) ?: return null
    val name = CargoProjects.binaryPaths(manifest)[path]
      ?: (if (path == "src/main.rs") CargoProjects.packageName(manifest) else SRC_BIN.matchEntire(path)?.groupValues?.get(1))
      ?: return null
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
    val path = (fileModule(file, crate) + enclosingModules(element) + element.text).joinToString("::")
    val isModule = keyword.text == "mod"
    return Test(crate, path, if (isModule) "$path::" else path, exact = !isModule && attributes.none(PARAMETERIZED::matches))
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

  /**
   * The module path of a file in its crate: src/a/b.rs and src/a/b/mod.rs are a::b, and crate roots have none. Each file
   * in src/bin, tests, benches and examples is a crate root too, as is main.rs of a folder there: tests/api/b.rs is b
   * next to tests/api/main.rs, and tests/common/mod.rs is common.
   */
  private fun fileModule(file: VirtualFile, crate: VirtualFile): List<String> {
    val path = VfsUtilCore.getRelativePath(file, crate) ?: return emptyList()
    val manifest = crate.findChild("Cargo.toml")?.let(VfsUtilCore::loadText).orEmpty()
    if (path in CargoProjects.binaryPaths(manifest)) return emptyList()
    val parts = path.removeSuffix(".rs").split('/')
    val root = when {
      parts.first() == "src" && parts.getOrNull(1) != "bin" -> return withoutRootName(parts.drop(1))
      parts.first() == "src" -> 2
      parts.first() in TARGET_FOLDERS -> 1
      else -> return emptyList()
    }
    val inFolder = parts.drop(root)
    if (inFolder.size == 1) return emptyList()
    val hasMain = crate.findFileByRelativePath(parts.take(root + 1).joinToString("/") + "/main.rs") != null
    return withoutRootName(if (hasMain) inFolder.drop(1) else inFolder)
  }

  private fun withoutRootName(modules: List<String>) = if (modules.lastOrNull() in setOf("lib", "main", "mod")) modules.dropLast(1) else modules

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

  private val TARGET_FOLDERS = setOf("tests", "benches", "examples")
  private val SRC_BIN = Regex("""src/bin/([^/]+?)(?:\.rs|/main\.rs)""")
  private val MODIFIER_TOKENS = setOf(T.ATTRIBUTE, T.KEYWORD, T.LPAREN, T.RPAREN, T.STRING)

  // #[test], #[tokio::test], #[tokio::test(flavor = "multi_thread")]; not #[test_case]
  private val TEST_ATTRIBUTE = Regex("""#\[\s*(?:\w+\s*::\s*)*test\b(?!_)[\s\S]*""")

  // rstest and test_case turn the function into a module with one test per case, which --exact would not find
  private val PARAMETERIZED = Regex("""#\[\s*(?:\w+\s*::\s*)*(?:rstest|test_case|test_matrix)\b[\s\S]*""")
  private val CFG_TEST = Regex("""#\[\s*cfg\s*\(\s*test\s*\)\s*]""")
}
