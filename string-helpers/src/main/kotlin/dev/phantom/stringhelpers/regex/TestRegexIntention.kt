// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.stringhelpers.regex

import com.intellij.codeInsight.intention.PsiElementBaseIntentionAction
import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiLiteralExpression
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import dev.phantom.stringhelpers.StringHelpersBundle
import java.awt.BorderLayout
import javax.swing.JPanel
import javax.swing.event.DocumentEvent

/** Alt+Enter on a regex literal opens a popup that runs it against text the user types. */
class TestRegexIntention : PsiElementBaseIntentionAction() {
  override fun getFamilyName() = StringHelpersBundle.message("regex.intention")

  override fun getText() = familyName

  override fun startInWriteAction() = false

  override fun generatePreview(project: Project, editor: Editor, file: PsiFile): IntentionPreviewInfo = IntentionPreviewInfo.EMPTY

  override fun isAvailable(project: Project, editor: Editor?, element: PsiElement) = literal(element) != null

  override fun invoke(project: Project, editor: Editor?, element: PsiElement) {
    val regex = literal(element)?.value as? String ?: return
    val field = JBTextField(SAMPLE_COLUMNS)
    val result = JBLabel()
    fun update() {
      result.text = "<html>" + RegexCheck.summary(regex, field.text).joinToString("<br>") { escape(it) } + "</html>"
    }
    field.document.addDocumentListener(
      object : DocumentAdapter() {
        override fun textChanged(e: DocumentEvent) = update()
      },
    )
    update()
    val panel = JPanel(BorderLayout(0, JBUI.scale(GAP))).apply {
      border = JBUI.Borders.empty(GAP)
      add(JBLabel(StringHelpersBundle.message("regex.sample")), BorderLayout.NORTH)
      add(field, BorderLayout.CENTER)
      add(result, BorderLayout.SOUTH)
    }
    val popup = JBPopupFactory.getInstance().createComponentPopupBuilder(panel, field)
      .setTitle(StringHelpersBundle.message("regex.popup.title", regex))
      .setRequestFocus(true)
      .setResizable(true)
      .setMovable(true)
      .createPopup()
    if (editor != null) popup.showInBestPositionFor(editor) else popup.showCenteredInCurrentWindow(project)
  }

  private fun literal(element: PsiElement): PsiLiteralExpression? =
    PsiTreeUtil.getParentOfType(element, PsiLiteralExpression::class.java, false)?.takeIf { RegexTargets.isRegex(it) }

  private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

  private companion object {
    const val SAMPLE_COLUMNS = 40
    const val GAP = 6
  }
}
