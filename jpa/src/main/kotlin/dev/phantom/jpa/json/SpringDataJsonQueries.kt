// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jpa.json

import com.intellij.psi.PsiClass
import dev.phantom.jpa.core.DerivedQuery
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiMethod
import org.jetbrains.uast.UAnnotation
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.UMethod
import org.jetbrains.uast.UNamedExpression
import org.jetbrains.uast.UPolyadicExpression
import org.jetbrains.uast.getParentOfType
import org.jetbrains.uast.toUElement

/** Where a string holding Spring Data Mongo or Elasticsearch query JSON sits: the annotation, its attribute and the method. */
internal class JsonQuerySite(val annotation: String, val attribute: String, val method: PsiMethod?) {
  val isMongoFilter: Boolean get() = annotation == SpringDataJsonQueries.MONGO_QUERY && attribute in MONGO_FIELD_ATTRIBUTES
  val isElastic: Boolean get() = annotation == SpringDataJsonQueries.ELASTIC_QUERY

  private companion object {
    // value is the filter, fields the projection, sort the order: their keys are all document fields
    val MONGO_FIELD_ATTRIBUTES = setOf("value", "fields", "sort")
  }
}

internal object SpringDataJsonQueries {
  const val MONGO_QUERY: String = "org.springframework.data.mongodb.repository.Query"
  const val MONGO_AGGREGATION: String = "org.springframework.data.mongodb.repository.Aggregation"
  const val ELASTIC_QUERY: String = "org.springframework.data.elasticsearch.annotations.Query"

  private val JSON_ATTRIBUTES = mapOf(
    MONGO_QUERY to setOf("value", "fields", "sort"),
    MONGO_AGGREGATION to setOf("value", "pipeline"),
    ELASTIC_QUERY to setOf("value", "query"),
  )
  private const val MAX_DEPTH = 6
  private val PLACEHOLDER = Regex("\\?\\d+|[?:]#\\{")
  private val SHORT_NAMES = JSON_ATTRIBUTES.keys.map { it.substringAfterLast('.') }.toSet()

  /**
   * The query annotation attribute that [host] is the value of, directly or as an array element. Strings whose source
   * text names none of the annotations' short names nearby are rejected before UAST conversion.
   */
  fun site(host: PsiElement): JsonQuerySite? {
    // Java's PsiAnnotation and Kotlin's KtAnnotationEntry both start with '@', a few levels above the string
    val annotationPsi = generateSequence(host.parent) { it.parent }.take(MAX_DEPTH).firstOrNull { it.text.startsWith("@") } ?: return null
    if (SHORT_NAMES.none { annotationPsi.text.startsWith("@$it") || annotationPsi.text.contains(".$it(") }) return null
    var element: UElement? = host.toUElement() ?: return null
    var attribute = "value"
    while (element != null && element !is UAnnotation) {
      if (element is UNamedExpression) element.name?.let { attribute = it } else if (!isValuePart(element, host)) return null
      element = element.uastParent
    }
    val annotation = element as? UAnnotation ?: return null
    val name = annotation.qualifiedName ?: return null
    if (attribute !in JSON_ATTRIBUTES[name].orEmpty()) return null
    return JsonQuerySite(name, attribute, annotation.getParentOfType<UMethod>()?.javaPsi)
  }

  /** The string itself, the Kotlin template around it, or an array initializer holding it. */
  private fun isValuePart(element: UElement, host: PsiElement): Boolean =
    element is UCallExpression || element is UPolyadicExpression || (element is UExpression && element.sourcePsi === host)

  /** Placeholder for a repository method argument or a SpEL expression, replaced by a number in the injected JSON. */
  fun placeholders(text: String, from: Int, to: Int): List<IntRange> {
    val result = ArrayList<IntRange>()
    val bounded = text.substring(0, to)
    var match = PLACEHOLDER.find(bounded, from)
    while (match != null) {
      val end = if (match.value.endsWith("{")) spelEnd(text, match.range.last, to) ?: return result else match.range.last
      result += match.range.first..end
      match = PLACEHOLDER.find(bounded, end + 1)
    }
    return result
  }

  /** The offset of the brace closing the SpEL block that opens at [open], counting nested braces. */
  private fun spelEnd(text: String, open: Int, to: Int): Int? {
    var depth = 0
    for (i in open until to) {
      when (text[i]) {
        '{' -> depth++
        '}' -> if (--depth == 0) return i
      }
    }
    return null
  }

  fun entityClass(method: PsiMethod?): PsiClass? {
    val repository = method?.containingClass ?: return null
    return DerivedQuery.entityOf(repository)?.takeIf { it.qualifiedName?.startsWith("java.") == false }
  }
}
