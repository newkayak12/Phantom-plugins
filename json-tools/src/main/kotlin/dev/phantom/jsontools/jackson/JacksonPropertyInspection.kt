// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jsontools.jackson

import com.intellij.codeInsight.AnnotationUtil
import com.intellij.codeInspection.AbstractBaseJavaLocalInspectionTool
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.JavaElementVisitor
import com.intellij.psi.PsiAnnotation
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiModifier
import com.intellij.psi.PsiModifierListOwner
import com.intellij.psi.PsiNamedElement
import dev.phantom.jsontools.JsonToolsBundle

/**
 * Reports fields and record components of one class that Jackson maps to the same JSON name, which fails at runtime with
 * "Conflicting/ambiguous property name definitions", and @JsonProperty on a field that @JsonIgnore also marks, where the
 * ignore wins and the property silently disappears.
 */
class JacksonPropertyInspection : AbstractBaseJavaLocalInspectionTool() {
  override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor = object : JavaElementVisitor() {
    override fun visitClass(aClass: PsiClass) {
      // A record has no instance fields of its own; its implicit fields repeat the component annotations.
      val members = if (aClass.isRecord) aClass.recordComponents.toList() else aClass.fields.filterNot { it.hasModifierProperty(PsiModifier.STATIC) }
      val named = members.mapNotNull { member -> member.annotation(JSON_PROPERTY)?.let { Triple(member, it, jsonName(member, it)) } }
      for ((_, annotation, name) in named.groupBy { it.third }.values.filter { it.size > 1 }.flatMap { it.drop(1) }) {
        holder.registerProblem(annotation, JsonToolsBundle.message("inspection.jackson.duplicate", name))
      }
      for ((member, annotation, _) in named) {
        val ignore = member.annotation(JSON_IGNORE) ?: continue
        if (AnnotationUtil.getBooleanAttributeValue(ignore, "value") != false) {
          holder.registerProblem(annotation, JsonToolsBundle.message("inspection.jackson.ignored"))
        }
      }
    }
  }

  private fun PsiModifierListOwner.annotation(fqn: String): PsiAnnotation? = modifierList?.findAnnotation(fqn)

  // Jackson uses the field name when @JsonProperty has no value.
  private fun jsonName(member: PsiModifierListOwner, annotation: PsiAnnotation): String =
    AnnotationUtil.getStringAttributeValue(annotation, "value").takeUnless { it.isNullOrEmpty() } ?: (member as PsiNamedElement).name.orEmpty()

  private companion object {
    const val JSON_PROPERTY = "com.fasterxml.jackson.annotation.JsonProperty"
    const val JSON_IGNORE = "com.fasterxml.jackson.annotation.JsonIgnore"
  }
}
