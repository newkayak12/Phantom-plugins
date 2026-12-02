// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.docker.dockerfile

import com.intellij.codeInsight.navigation.actions.GotoDeclarationHandler
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.impl.FakePsiElement

/**
 * Ctrl+B from a build stage name to the `FROM ... AS <name>` that starts it: in `COPY --from=<name>`, `ADD --from`,
 * `RUN --mount=...,from=<name>` and `FROM <name>`. A Dockerfile has no PSI of its own, so the target is an offset.
 */
class DockerfileStageGotoDeclarationHandler : GotoDeclarationHandler {
  override fun getGotoDeclarationTargets(source: PsiElement?, offset: Int, editor: Editor?): Array<PsiElement>? {
    val file = source?.containingFile ?: return null
    val dockerfile = Dockerfile.of(file) ?: return null
    val text = file.viewProvider.contents
    val stages = stages(dockerfile, text)
    if (stages.isEmpty()) return null
    val instruction = dockerfile.instructions.firstOrNull { it.argsRange.containsOffset(offset) } ?: return null
    val (name, _) = nameAt(instruction, text, offset) ?: return null
    // a stage can only be used after it is defined
    val stage = stages.lastOrNull { it.name.equals(name, ignoreCase = true) && it.offset < instruction.keywordRange.startOffset } ?: return null
    return arrayOf(StageTarget(file, stage.offset, stage.name))
  }

  class Stage(val name: String, val offset: Int)

  companion object {
    private val FROM_FLAG = Regex("""--from=([^\s]+)""")
    private val MOUNT_FROM = Regex("""--mount=(?:\S*?,)?from=([^,\s]+)""")

    fun stages(dockerfile: Dockerfile, text: CharSequence): List<Stage> = dockerfile.instructions.filter { it.upper == "FROM" }.mapNotNull { from ->
      val operands = from.operands
      val asAt = operands.indexOfFirst { it.equals("AS", ignoreCase = true) }
      val name = operands.getOrNull(asAt + 1)?.takeIf { asAt >= 0 } ?: return@mapNotNull null
      val at = indexIn(text, from.argsRange, name, wholeWord = true) ?: return@mapNotNull null
      Stage(name, at)
    }

    /**
     * First [image] in [args] not inside a longer image reference: no letter, digit or one of `_./:-` right before or
     * after it. Searched by hand rather than with a pattern compiled per call.
     */
    private fun standaloneIndex(args: String, image: String): Int? {
      var at = args.indexOf(image)
      while (at >= 0) {
        val end = at + image.length
        val freeBefore = at == 0 || !isImageChar(args[at - 1])
        val freeAfter = end == args.length || !isImageChar(args[end])
        if (freeBefore && freeAfter) return at
        at = args.indexOf(image, at + 1)
      }
      return null
    }

    private fun isImageChar(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_./:-"

    /** The stage name under [offset] in [instruction], with its range. */
    fun nameAt(instruction: Dockerfile.Instruction, text: CharSequence, offset: Int): Pair<String, TextRange>? =
      names(instruction, text).firstOrNull { (_, range) -> offset >= range.startOffset && offset <= range.endOffset }

    /** Every place in [instruction] that can name a stage: `--from=` of COPY/ADD, `from=` of a RUN mount, the image of FROM. */
    fun names(instruction: Dockerfile.Instruction, text: CharSequence): List<Pair<String, TextRange>> {
      val args = text.subSequence(instruction.argsRange.startOffset, instruction.argsRange.endOffset).toString()
      val base = instruction.argsRange.startOffset
      val candidates = buildList {
        when (instruction.upper) {
          "COPY", "ADD" -> FROM_FLAG.findAll(args).forEach { add(it.groups[1]!!) }
          "RUN" -> MOUNT_FROM.findAll(args).forEach { add(it.groups[1]!!) }
          "FROM" -> instruction.operands.firstOrNull()?.let { image ->
            standaloneIndex(args, image)?.let { add(MatchGroup(image, it until it + image.length)) }
          }
        }
      }
      return candidates.map { it.value to TextRange(base + it.range.first, base + it.range.last + 1) }
    }

    /** Where later instructions use [stage], up to a stage that takes the same name again. */
    fun usages(dockerfile: Dockerfile, text: CharSequence, stage: Stage, stages: List<Stage>): List<TextRange> {
      val redefined = stages.firstOrNull { it.offset > stage.offset && it.name.equals(stage.name, ignoreCase = true) }?.offset ?: Int.MAX_VALUE
      return dockerfile.instructions.filter { it.keywordRange.startOffset > stage.offset && it.keywordRange.startOffset < redefined }
        .flatMap { names(it, text) }.filter { it.first.equals(stage.name, ignoreCase = true) }.map { it.second }
    }

    private fun indexIn(text: CharSequence, range: TextRange, word: String, wholeWord: Boolean): Int? {
      val args = text.subSequence(range.startOffset, range.endOffset).toString()
      val m = Regex((if (wholeWord) """(?<!\S)""" else "") + Regex.escape(word) + (if (wholeWord) """(?!\S)""" else "")).findAll(args).lastOrNull() ?: return null
      return range.startOffset + m.range.first
    }
  }

  /** A place in the Dockerfile: navigating opens the file there. */
  class StageTarget(private val file: PsiFile, private val offset: Int, private val stageName: String) : FakePsiElement() {
    override fun getParent(): PsiElement = file
    override fun getContainingFile(): PsiFile = file
    override fun getTextOffset(): Int = offset
    override fun getTextRange(): TextRange = TextRange(offset, offset + stageName.length)
    override fun getName(): String = stageName
    override fun getPresentableText(): String = stageName
    override fun getLocationString(): String = file.name
    override fun isValid(): Boolean = file.isValid
    override fun canNavigate(): Boolean = true
    override fun navigate(requestFocus: Boolean) {
      val virtualFile = file.virtualFile ?: return
      OpenFileDescriptor(file.project, virtualFile, offset).navigate(requestFocus)
    }
  }
}
