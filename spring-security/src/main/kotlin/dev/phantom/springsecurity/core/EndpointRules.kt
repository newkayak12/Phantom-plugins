// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.springsecurity.core

import com.intellij.codeInsight.AnnotationUtil
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProviderDescriptor
import com.intellij.icons.AllIcons
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiAnnotation
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiIdentifier
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiReferenceExpression
import javax.swing.Icon

/** A controller endpoint; [httpMethod] is null for a @RequestMapping without a method, which serves every method. */
data class Endpoint(val httpMethod: String?, val path: String)

/** The filter chain that takes an endpoint's requests, and its first authorizeHttpRequests rule that matches. */
data class EndpointDecision(val endpoint: Endpoint, val chain: FilterChain?, val rule: AccessRule?)

/**
 * Applies the filter chains read by [FilterChains] to Spring MVC mappings the way Spring Security does at runtime:
 * the first chain whose securityMatcher matches, then the first rule of that chain that matches. Patterns follow
 * PathPattern (`*`, `**`, `?`, `{var}`); rules with an HTTP method do not apply to an endpoint without one.
 */
object EndpointRules {
  private const val WEB = "org.springframework.web.bind.annotation."
  private val MAPPINGS = mapOf(
    "GetMapping" to "GET", "PostMapping" to "POST", "PutMapping" to "PUT", "DeleteMapping" to "DELETE", "PatchMapping" to "PATCH",
    "RequestMapping" to null,
  ).mapKeys { WEB + it.key }

  fun endpoints(method: PsiMethod): List<Endpoint> {
    val annotation = method.annotations.firstOrNull { it.qualifiedName in MAPPINGS } ?: return emptyList()
    val httpMethod = MAPPINGS[annotation.qualifiedName] ?: requestMethod(annotation)
    val prefixes = method.containingClass?.getAnnotation(WEB + "RequestMapping")?.let(::paths)?.ifEmpty { null } ?: listOf("")
    return prefixes.flatMap { prefix -> paths(annotation).ifEmpty { listOf("") }.map { Endpoint(httpMethod, join(prefix, it)) } }
  }

  fun decide(chains: List<FilterChain>, endpoint: Endpoint): EndpointDecision {
    val chain = chains.firstOrNull { it.matchesEveryRequest || it.securityMatchers.any { pattern -> matches(pattern, endpoint.path) } }
    val rule = chain?.rules?.firstOrNull { rule ->
      rule.isAnyRequest || (rule.httpMethod == null || rule.httpMethod == endpoint.httpMethod) && rule.patterns.any { matches(it, endpoint.path) }
    }
    return EndpointDecision(endpoint, chain, rule)
  }

  fun matches(pattern: String, path: String): Boolean = toRegex(pattern).matches(path)

  private fun toRegex(pattern: String): Regex {
    val out = StringBuilder()
    var i = 0
    while (i < pattern.length) {
      when {
        pattern.startsWith("/**", i) -> { out.append("(/.*)?"); i += 3 }
        pattern.startsWith("**", i) -> { out.append(".*"); i += 2 }
        pattern[i] == '*' -> { out.append("[^/]*"); i++ }
        pattern[i] == '?' -> { out.append("[^/]"); i++ }
        pattern[i] == '{' && pattern.indexOf('}', i) > 0 -> { out.append("[^/]+"); i = pattern.indexOf('}', i) + 1 }
        else -> { out.append(Regex.escape(pattern[i].toString())); i++ }
      }
    }
    return Regex(out.toString())
  }

  private fun paths(annotation: PsiAnnotation): List<String> {
    val helper = JavaPsiFacade.getInstance(annotation.project).constantEvaluationHelper
    return listOf("value", "path").flatMap { AnnotationUtil.arrayAttributeValues(annotation.findDeclaredAttributeValue(it)) }
      .mapNotNull { helper.computeConstantExpression(it) as? String }
  }

  private fun requestMethod(annotation: PsiAnnotation): String? =
    AnnotationUtil.arrayAttributeValues(annotation.findDeclaredAttributeValue("method"))
      .singleOrNull()?.let { (it as? PsiReferenceExpression)?.referenceName }

  private fun join(prefix: String, path: String): String {
    val joined = "/" + listOf(prefix, path).map { it.trim('/') }.filter { it.isNotEmpty() }.joinToString("/")
    return if (path.endsWith("/") && joined != "/") "$joined/" else joined
  }
}

/** A gutter icon on controller methods whose tooltip names the filter chain and rule that authorize their requests. */
class EndpointRuleLineMarkerProvider : LineMarkerProviderDescriptor() {
  override fun getName(): String = PhantomSpringSecurityBundle.message("endpoint.marker.name")

  override fun getIcon(): Icon = AllIcons.Diff.Lock

  override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
    if (element !is PsiIdentifier) return null
    val method = element.parent as? PsiMethod ?: return null
    if (method.nameIdentifier != element || EndpointRules.endpoints(method).isEmpty()) return null
    if (!SecurityGate.isSecurityElement(method) || FilterChains.all(method.project).isEmpty()) return null
    return LineMarkerInfo(element, element.textRange, icon, { tooltip(method) }, null, GutterIconRenderer.Alignment.LEFT, { name })
  }

  companion object {
    fun tooltip(method: PsiMethod): String {
      val chains = FilterChains.all(method.project)
      val lines = EndpointRules.endpoints(method).map { describe(chains, EndpointRules.decide(chains, it)) }
      return lines.joinToString("<br>", "<html>", "</html>") { StringUtil.escapeXmlEntities(it) }
    }

    fun describe(chains: List<FilterChain>, decision: EndpointDecision): String {
      val endpoint = listOfNotNull(decision.endpoint.httpMethod, decision.endpoint.path).joinToString(" ")
      val chain = decision.chain ?: return PhantomSpringSecurityBundle.message("endpoint.no.chain", endpoint)
      val position = chains.indexOf(chain) + 1
      val rule = decision.rule ?: return PhantomSpringSecurityBundle.message("endpoint.no.rule", endpoint, chain.method.name, position)
      return PhantomSpringSecurityBundle.message("endpoint.rule", endpoint, chain.method.name, position, FilterChainLineMarkerProvider.describe(rule))
    }
  }
}
