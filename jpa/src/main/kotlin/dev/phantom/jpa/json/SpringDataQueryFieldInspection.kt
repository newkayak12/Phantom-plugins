// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jpa.json

import com.intellij.codeInsight.AnnotationUtil
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.json.psi.JsonArray
import com.intellij.json.psi.JsonElementVisitor
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonProperty
import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.psi.CommonClassNames
import com.intellij.psi.PsiArrayType
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiField
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiModifier
import com.intellij.psi.PsiType
import com.intellij.psi.util.InheritanceUtil
import com.intellij.psi.util.PsiUtil
import dev.phantom.jpa.core.GhostMode
import dev.phantom.jpa.core.PhantomJpaBundle

/**
 * Reports document fields in Spring Data MongoDB `@Query` filters, projections and sorts, and in the field positions of
 * Spring Data Elasticsearch `@Query` leaf queries, that the repository's domain type does not have.
 */
class SpringDataQueryFieldInspection : LocalInspectionTool() {
  override fun isAvailableForFile(file: PsiFile): Boolean = !GhostMode.enabled && file is JsonFile

  override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor {
    val file = holder.file
    val host = InjectedLanguageManager.getInstance(holder.project).getInjectionHost(file) ?: return PsiElementVisitor.EMPTY_VISITOR
    val site = SpringDataJsonQueries.site(host)?.takeIf { it.isMongoFilter || it.isElastic } ?: return PsiElementVisitor.EMPTY_VISITOR
    val entity = SpringDataJsonQueries.entityClass(site.method) ?: return PsiElementVisitor.EMPTY_VISITOR
    return object : JsonElementVisitor() {
      override fun visitProperty(property: JsonProperty) {
        val name = property.name
        if (name.isEmpty() || name.startsWith("$") || !isFieldKey(property, site.isElastic)) return
        val path = if (site.isElastic) listOf(name.substringBefore('.')) else name.split('.')
        if (resolves(entity, path, site.isElastic)) return
        holder.registerProblem(
          property.nameElement,
          PhantomJpaBundle.message("spring.data.query.unknown.field", name, entity.name ?: ""),
          ProblemHighlightType.GENERIC_ERROR_OR_WARNING,
        )
      }
    }
  }

  private fun isFieldKey(property: JsonProperty, elastic: Boolean): Boolean {
    val obj = property.parent as? JsonObject ?: return false
    val parent = obj.parent
    if (elastic) return (parent as? JsonProperty)?.name in ELASTIC_FIELD_QUERIES
    return when (parent) {
      is JsonFile -> true
      is JsonArray -> (parent.parent as? JsonProperty)?.name in MONGO_LOGICAL
      else -> false
    }
  }

  /** Follows [path] through the fields of [type]; stops, and accepts the rest, at maps, unknown types and JDK classes. */
  private fun resolves(type: PsiClass, path: List<String>, elastic: Boolean): Boolean {
    var current: PsiClass? = type
    for (segment in path) {
      val owner = current ?: return true
      if (segment.isEmpty()) return false
      if (segment.all { it.isDigit() } || segment.startsWith("$")) continue
      if (owner.qualifiedName?.startsWith("java.") == true || InheritanceUtil.isInheritor(owner, CommonClassNames.JAVA_UTIL_MAP)) return true
      val field = owner.allFields.firstOrNull { !it.hasModifierProperty(PsiModifier.STATIC) && segment in documentNames(it, elastic) } ?: return false
      current = elementClass(field.type)
    }
    return true
  }

  private fun documentNames(field: PsiField, elastic: Boolean): Set<String> {
    val names = mutableSetOf<String>()
    val fieldAnnotation = if (elastic) ELASTIC_FIELD else MONGO_FIELD
    // Kotlin puts an annotation on a constructor property onto the constructor parameter by default
    val parameter = field.containingClass?.constructors?.flatMap { it.parameterList.parameters.asList() }?.firstOrNull { it.name == field.name }
    for (annotation in listOfNotNull(field.getAnnotation(fieldAnnotation), parameter?.getAnnotation(fieldAnnotation))) {
      for (attribute in listOf("value", "name")) {
        AnnotationUtil.getDeclaredStringAttributeValue(annotation, attribute)?.takeIf { it.isNotEmpty() }?.let(names::add)
      }
    }
    // Spring Data stores the property under the @Field name only
    if (names.isEmpty()) names += field.name
    if (!elastic && (isId(field) || parameter?.hasAnnotation(ID) == true)) names += "_id"
    return names
  }

  private fun isId(field: PsiField): Boolean = field.hasAnnotation(ID) || field.name == "id"

  private fun elementClass(type: PsiType): PsiClass? {
    if (type is PsiArrayType) return PsiUtil.resolveClassInClassTypeOnly(type.componentType)
    val resolved = PsiUtil.resolveClassInClassTypeOnly(type) ?: return null
    if (InheritanceUtil.isInheritor(resolved, CommonClassNames.JAVA_LANG_ITERABLE)) {
      return PsiUtil.extractIterableTypeParameter(type, false)?.let { PsiUtil.resolveClassInClassTypeOnly(it) }
    }
    return resolved
  }

  private companion object {
    const val MONGO_FIELD = "org.springframework.data.mongodb.core.mapping.Field"
    const val ELASTIC_FIELD = "org.springframework.data.elasticsearch.annotations.Field"
    const val ID = "org.springframework.data.annotation.Id"
    val MONGO_LOGICAL = setOf("\$and", "\$or", "\$nor")
    /** Elasticsearch leaf queries whose object keys are field names. */
    val ELASTIC_FIELD_QUERIES = setOf(
      "match", "match_phrase", "match_phrase_prefix", "match_bool_prefix", "term", "terms", "range", "prefix", "wildcard", "regexp", "fuzzy",
    )
  }
}
