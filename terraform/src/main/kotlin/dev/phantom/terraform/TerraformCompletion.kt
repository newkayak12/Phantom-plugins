// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.terraform

import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Completes block types at the top level, resource and data source types in the first label of `resource` and `data`,
 * and argument and nested block names in their bodies. The names come from [TerraformSchemas], a list bundled with the
 * plugin, so completion works offline and never asks a provider registry.
 */
class TerraformCompletionContributor : CompletionContributor() {
  override fun fillCompletionVariants(parameters: CompletionParameters, result: CompletionResultSet) {
    val position = parameters.position
    val file = position.containingFile as? HclFile ?: return
    if (!file.isConfiguration) return
    val label = PsiTreeUtil.getParentOfType(position, HclLabel::class.java)
    if (label != null) {
      completeType(label, result)
      return
    }
    if (!startsLine(parameters, result.prefixMatcher.prefix.length)) return
    val block = enclosingBlock(position)
    val names = when {
      block == null -> TerraformSchemas.TOP_LEVEL_BLOCKS
      block.type == "resource" || block.type == "data" ->
        TerraformSchemas.arguments(block.type, block.labels.firstOrNull()?.value.orEmpty()) + TerraformSchemas.META_ARGUMENTS
      else -> return
    }
    names.forEach { result.addElement(LookupElementBuilder.create(it).bold()) }  }

  private fun completeType(label: HclLabel, result: CompletionResultSet) {
    val block = label.parent as? HclBlock ?: return
    if (block.labels.firstOrNull() != label) return
    TerraformSchemas.types(block.type).forEach { result.addElement(LookupElementBuilder.create(it).withTypeText(block.type)) }
  }

  /** A lone word on a line parses as the type of an unfinished block, so the block the name goes into is the one around it. */
  private fun enclosingBlock(position: PsiElement): HclBlock? {
    val inner = PsiTreeUtil.getParentOfType(position, HclBlock::class.java) ?: return null
    val typeWord = inner.node.findChildByType(HclTokens.WORDS)
    return if (typeWord != null && typeWord.textRange.contains(position.textRange)) PsiTreeUtil.getParentOfType(inner, HclBlock::class.java) else inner
  }

  /** Argument and block names start a line; anything after `=` is an expression this contributor leaves alone. */
  private fun startsLine(parameters: CompletionParameters, prefixLength: Int): Boolean {
    val text = parameters.editor.document.charsSequence
    var i = parameters.offset - prefixLength - 1
    while (i >= 0 && (text[i] == ' ' || text[i] == '\t')) i--
    return i < 0 || text[i] == '\n' || text[i] == '{'
  }
}

/** Bundled names of block types and of the arguments of common provider resources, read once from `terraform-schemas.txt`. */
object TerraformSchemas {
  val TOP_LEVEL_BLOCKS: List<String> =
    listOf("resource", "data", "variable", "output", "locals", "module", "provider", "terraform", "moved", "removed", "import", "check")

  /** Arguments Terraform itself accepts in every resource and data block. */
  val META_ARGUMENTS: List<String> = listOf("count", "for_each", "depends_on", "provider", "lifecycle")

  /** `resource` or `data` to type to argument names. */
  private val schemas: Map<String, Map<String, List<String>>> by lazy {
    val lines = TerraformSchemas::class.java.getResourceAsStream("/terraform-schemas.txt")?.bufferedReader()?.readLines().orEmpty()
    lines.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith('#') }.mapNotNull { line ->
      val (head, args) = line.split(':', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
      val (kind, type) = head.trim().split(' ').takeIf { it.size == 2 } ?: return@mapNotNull null
      Triple(kind, type, args.split(',').map { it.trim() }.filter { it.isNotEmpty() })
    }.groupBy({ it.first }) { it.second to it.third }.mapValues { (_, v) -> v.toMap() }
  }

  fun types(kind: String): Set<String> = schemas[kind]?.keys.orEmpty()

  fun arguments(kind: String, type: String): List<String> = schemas[kind]?.get(type).orEmpty()
}