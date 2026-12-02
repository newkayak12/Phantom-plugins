// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jpa.json

import com.intellij.json.json5.Json5Language
import com.intellij.lang.injection.MultiHostInjector
import com.intellij.lang.injection.MultiHostRegistrar
import com.intellij.openapi.util.TextRange
import com.intellij.psi.ElementManipulators
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiLanguageInjectionHost

/**
 * Injects JSON5 into Spring Data MongoDB `@Query`/`@Aggregation` and Spring Data Elasticsearch `@Query` strings. JSON5
 * because Mongo queries are usually written with single quotes and unquoted `$` operators. Argument placeholders
 * (`?0`, `?#{...}`, `:#{...}`) are left out of the injected text and stand for `0` there, so they do not show as
 * JSON errors.
 */
class SpringDataJsonQueryInjector : MultiHostInjector {
  override fun elementsToInjectIn(): List<Class<out PsiElement>> = listOf(PsiLanguageInjectionHost::class.java)

  override fun getLanguagesToInject(registrar: MultiHostRegistrar, context: PsiElement) {
    val host = context as? PsiLanguageInjectionHost ?: return
    val language = host.language.id
    if (language != "JAVA" && language != "kotlin") return
    if (!host.isValidHost || !host.text.contains('{')) return
    SpringDataJsonQueries.site(host) ?: return
    val value = ElementManipulators.getValueTextRange(host)
    val text = host.text
    registrar.startInjecting(Json5Language.INSTANCE)
    var start = value.startOffset
    for (placeholder in SpringDataJsonQueries.placeholders(text, value.startOffset, value.endOffset)) {
      registrar.addPlace(null, PLACEHOLDER_VALUE, host, TextRange(start, placeholder.first))
      start = placeholder.last + 1
    }
    registrar.addPlace(null, null, host, TextRange(start, value.endOffset))
    registrar.doneInjecting()
  }

  private companion object {
    const val PLACEHOLDER_VALUE = "0"
  }
}
