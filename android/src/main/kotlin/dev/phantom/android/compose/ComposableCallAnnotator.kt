// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android.compose

import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.resolution.singleFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNameReferenceExpression

/**
 * Colors the callee of a call to a `@Composable` function, as Android Studio's Compose plugin does, so composable calls
 * (`Text`, `Column`, `item {}`) stand out from ordinary calls.
 */
class ComposableCallAnnotator : Annotator {
  override fun annotate(element: PsiElement, holder: AnnotationHolder) {
    val call = element as? KtCallExpression ?: return
    val callee = call.calleeExpression as? KtNameReferenceExpression ?: return
    // Resolving every call is the expensive part; a file that imports nothing from Compose cannot call a composable
    if (!usesCompose(call.containingKtFile)) return
    val composable = analyze(call) {
      val symbol = call.resolveToCall()?.singleFunctionCallOrNull()?.symbol ?: return@analyze false
      COMPOSABLE in symbol.annotations
    }
    if (composable) {
      holder.newSilentAnnotation(HighlightSeverity.INFORMATION).range(callee).textAttributes(COMPOSABLE_CALL).create()
    }
  }

  private fun usesCompose(file: KtFile): Boolean =
    file.packageFqName.asString().startsWith("androidx.compose") ||
      file.importDirectives.any { it.importedFqName?.asString()?.startsWith("androidx.compose.") == true }

  companion object {
    private val COMPOSABLE = ClassId.fromString("androidx/compose/runtime/Composable")

    /** Default colors are in ComposableCallDefault.xml and ComposableCallDarcula.xml. */
    val COMPOSABLE_CALL: TextAttributesKey =
      TextAttributesKey.createTextAttributesKey("PHANTOM_COMPOSABLE_CALL", DefaultLanguageHighlighterColors.FUNCTION_CALL)
  }
}
