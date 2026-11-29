// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.springsecurity.core

import com.intellij.codeInspection.AbstractBaseJavaLocalInspectionTool
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.JavaElementVisitor
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiAnnotation
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiLiteralExpression
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiNameValuePair
import com.intellij.psi.PsiParameter
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiReferenceBase
import com.intellij.psi.PsiReferenceContributor
import com.intellij.psi.PsiReferenceProvider
import com.intellij.psi.PsiReferenceRegistrar
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.util.ProcessingContext

/** A function call or a `#variable` in a method security expression; [range] is relative to the literal's text. */
data class SpelToken(val name: String, val range: TextRange)

/**
 * The SpEL in @PreAuthorize, @PostAuthorize, @PreFilter and @PostFilter. Community has no SpEL language, so the expression
 * is scanned as text: root function calls (`hasRole(...)`) and method parameters (`#id`). Bean calls (`@bean.m()`),
 * member calls (`a.b()`) and SpEL string literals are skipped.
 */
object MethodSecurityExpressions {
  private val ANNOTATIONS = setOf("PreAuthorize", "PostAuthorize", "PreFilter", "PostFilter")
    .map { "org.springframework.security.access.prepost.$it" }.toSet()
  private const val PARAM_NAME = "org.springframework.security.core.parameters.P"
  private const val SPRING_PARAM = "org.springframework.data.repository.query.Param"

  /** SecurityExpressionRoot and MethodSecurityExpressionOperations as of Spring Security 6; the library adds newer ones. */
  private val KNOWN_FUNCTIONS = setOf(
    "hasRole", "hasAnyRole", "hasAllRoles", "hasAuthority", "hasAnyAuthority", "hasAllAuthorities", "hasPermission",
    "isAnonymous", "isAuthenticated", "isRememberMe", "isFullyAuthenticated", "permitAll", "denyAll", "T",
  )
  private val ROOTS = listOf(
    "org.springframework.security.access.expression.SecurityExpressionRoot",
    "org.springframework.security.access.expression.method.MethodSecurityExpressionOperations",
  )
  private val OPERATORS = setOf("and", "or", "not", "instanceof", "matches", "between", "eq", "ne", "lt", "gt", "le", "ge", "div", "mod", "new")
  private val SKIPPED_VARIABLES = setOf("root", "this")

  /** The annotated method when [literal] is the whole value of a method security annotation. */
  fun annotatedMethod(literal: PsiLiteralExpression): PsiMethod? {
    if (!literal.text.startsWith("\"") || literal.isTextBlock) return null
    val pair = literal.parent as? PsiNameValuePair ?: return null
    if (pair.attributeName != "value") return null
    val annotation = PsiTreeUtil.getParentOfType(pair, PsiAnnotation::class.java) ?: return null
    if (annotation.qualifiedName !in ANNOTATIONS) return null
    return PsiTreeUtil.getParentOfType(annotation, PsiMethod::class.java)
  }

  /** Functions an expression may call: the known root functions and every method of the project's expression roots. */
  fun functions(project: Project): Set<String> = CachedValuesManager.getManager(project).getCachedValue(project) {
    val facade = JavaPsiFacade.getInstance(project)
    val scope = GlobalSearchScope.allScope(project)
    val fromLibrary = ROOTS.mapNotNull { facade.findClass(it, scope) }.flatMap { root -> root.allMethods.map { it.name } }
    CachedValueProvider.Result.create(KNOWN_FUNCTIONS + fromLibrary, PsiModificationTracker.getInstance(project))
  }

  /** The name a parameter has in expressions: its @P or @Param value, else its own name. */
  fun variableName(parameter: PsiParameter): String? {
    for (fqn in listOf(PARAM_NAME, SPRING_PARAM)) {
      val value = parameter.getAnnotation(fqn)?.findAttributeValue("value") as? PsiLiteralExpression ?: continue
      return value.value as? String
    }
    return parameter.name
  }

  fun parameter(method: PsiMethod, name: String): PsiParameter? = method.parameterList.parameters.firstOrNull { variableName(it) == name }

  private enum class Kind { CALL, VARIABLE }
  private val WORD = Regex("[\\p{L}_$][\\p{L}\\p{N}_$]*")
  private val SPEL_STRING = Regex("'(?:[^']|'')*'")

  /** Calls and variables in [text], the literal's text including its quotes. */
  fun scan(text: String): Pair<List<SpelToken>, List<SpelToken>> {
    // SpEL strings become blanks of the same length, so offsets stay valid and their content is not scanned.
    val body = SPEL_STRING.replace(text.substring(0, text.length - 1)) { " ".repeat(it.value.length) }
    val calls = mutableListOf<SpelToken>()
    val variables = mutableListOf<SpelToken>()
    var previous: String? = null
    for (match in WORD.findAll(body, 1)) {
      val token = SpelToken(match.value, TextRange(match.range.first, match.range.last + 1))
      when (kind(body, token, previous)) {
        Kind.CALL -> calls += token
        Kind.VARIABLE -> variables += token
        null -> Unit
      }
      previous = match.value
    }
    return calls to variables
  }

  private fun kind(body: String, token: SpelToken, previous: String?): Kind? {
    val before = body.substring(1, token.range.startOffset).trimEnd().lastOrNull()
    val after = body.substring(token.range.endOffset).trimStart().firstOrNull()
    return when {
      before == '#' -> Kind.VARIABLE.takeIf { after != '(' && token.name !in SKIPPED_VARIABLES }
      before == '.' || before == '@' -> null
      after == '(' && token.name !in OPERATORS && previous != "new" -> Kind.CALL
      else -> null
    }
  }
}

/** A call to a function the security expression root does not have fails when the method is first called. */
class UnknownSecurityFunctionInspection : AbstractBaseJavaLocalInspectionTool() {
  override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor = object : JavaElementVisitor() {
    override fun visitLiteralExpression(expression: PsiLiteralExpression) {
      MethodSecurityExpressions.annotatedMethod(expression) ?: return
      val known = MethodSecurityExpressions.functions(expression.project)
      MethodSecurityExpressions.scan(expression.text).first.filter { it.name !in known }.forEach {
        holder.registerProblem(expression, it.range, PhantomSpringSecurityBundle.message("spel.unknown.problem", it.name))
      }
    }
  }
}

/** `#name` in a method security expression refers to the method parameter of that name, so it navigates and renames. */
class SecurityExpressionReferenceContributor : PsiReferenceContributor() {
  override fun registerReferenceProviders(registrar: PsiReferenceRegistrar) {
    registrar.registerReferenceProvider(PlatformPatterns.psiElement(PsiLiteralExpression::class.java), object : PsiReferenceProvider() {
      override fun getReferencesByElement(element: PsiElement, context: ProcessingContext): Array<PsiReference> {
        val literal = element as PsiLiteralExpression
        val method = MethodSecurityExpressions.annotatedMethod(literal) ?: return PsiReference.EMPTY_ARRAY
        return MethodSecurityExpressions.scan(literal.text).second.map { ParameterReference(literal, it, method) }.toTypedArray()
      }
    })
  }

  private class ParameterReference(literal: PsiLiteralExpression, private val token: SpelToken, private val method: PsiMethod) :
    PsiReferenceBase<PsiLiteralExpression>(literal, token.range, true) {
    override fun resolve(): PsiElement? = MethodSecurityExpressions.parameter(method, token.name)
    override fun getVariants(): Array<Any> = emptyArray()
  }
}
