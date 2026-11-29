// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.springcloud.yaml

import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.util.TextRange
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.ClassInheritorsSearch
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import com.intellij.psi.util.PsiTreeUtil
import dev.phantom.springcloud.SpringCloudBundle
import org.jetbrains.yaml.YAMLUtil
import org.jetbrains.yaml.psi.YAMLKeyValue
import org.jetbrains.yaml.psi.YAMLMapping
import org.jetbrains.yaml.psi.YAMLScalar
import org.jetbrains.yaml.psi.YAMLSequence
import org.jetbrains.yaml.psi.YAMLSequenceItem
import org.jetbrains.yaml.psi.YamlPsiElementVisitor

/** Whether a route entry names a predicate or a filter; [suffix] is the factory class name ending Gateway derives names from. */
enum class FactoryKind(val key: String, val baseClass: String, val suffix: String, val builtIn: Set<String>) {
  PREDICATE(
    "predicates", "org.springframework.cloud.gateway.handler.predicate.RoutePredicateFactory", "RoutePredicateFactory",
    setOf("After", "Before", "Between", "Cookie", "Header", "Host", "Method", "Path", "Query", "ReadBody", "RemoteAddr",
          "XForwardedRemoteAddr", "Weight", "CloudFoundryRouteService"),
  ),
  FILTER(
    "filters", "org.springframework.cloud.gateway.filter.factory.GatewayFilterFactory", "GatewayFilterFactory",
    setOf("AddRequestHeader", "AddRequestHeadersIfNotPresent", "AddRequestParameter", "AddResponseHeader", "CacheRequestBody",
          "CircuitBreaker", "DedupeResponseHeader", "FallbackHeaders", "JsonToGrpc", "LocalResponseCache", "MapRequestHeader",
          "ModifyRequestBody", "ModifyResponseBody", "PrefixPath", "PreserveHostHeader", "RedirectTo", "RemoveJsonAttributesResponseBody",
          "RemoveRequestHeader", "RemoveRequestParameter", "RemoveResponseHeader", "RequestHeaderSize", "RequestHeaderToRequestUri",
          "RequestRateLimiter", "RequestSize", "Retry", "RewriteLocationResponseHeader", "RewritePath", "RewriteRequestParameter",
          "RewriteResponseHeader", "SaveSession", "SecureHeaders", "SetPath", "SetRequestHeader", "SetRequestHostHeader",
          "SetRequestUri", "SetResponseHeader", "SetStatus", "StripPrefix", "TokenRelay"),
  ),
}

/** A predicate or filter name in a route: [range] is relative to the scalar. */
data class FactoryName(val kind: FactoryKind, val name: String, val range: TextRange)

/**
 * Spring Cloud Gateway (WebFlux) routes in YAML: `spring.cloud.gateway.routes` and, since 4.3,
 * `spring.cloud.gateway.server.webflux.routes`. Each predicate and filter is a shortcut (`Path=/api/{id}`) or a mapping
 * with `name:`. Names are the built-in factories plus every RoutePredicateFactory and GatewayFilterFactory class the project
 * and its libraries have, named as Gateway's NameUtils does: the class name without its suffix. The Web MVC gateway uses
 * other names and is not checked.
 */
object GatewayRoutes {
  private val ROUTES = setOf("spring.cloud.gateway.routes", "spring.cloud.gateway.server.webflux.routes")

  /** The predicate or filter name [scalar] holds, or null when it is not one. */
  fun nameIn(scalar: YAMLScalar): FactoryName? {
    val (kind, entry) = when (val parent = scalar.parent) {
      is YAMLSequenceItem -> (kindOf(parent) ?: return null) to scalar
      is YAMLKeyValue -> {
        if (parent.keyText != "name") return null
        val item = (parent.parent as? YAMLMapping)?.parent as? YAMLSequenceItem ?: return null
        (kindOf(item) ?: return null) to scalar
      }
      else -> return null
    }
    val value = entry.textValue
    val name = value.substringBefore('=').trim()
    if (name.isEmpty()) return null
    val start = entry.text.indexOf(name).takeIf { it >= 0 } ?: return null
    return FactoryName(kind, name, TextRange(start, start + name.length))
  }

  /** The kind of list [item] is in, when that list is a route's `predicates` or `filters`. */
  private fun kindOf(item: YAMLSequenceItem): FactoryKind? {
    val list = (item.parent as? YAMLSequence)?.parent as? YAMLKeyValue ?: return null
    val kind = FactoryKind.entries.firstOrNull { it.key == list.keyText } ?: return null
    val route = (list.parent as? YAMLMapping)?.parent as? YAMLSequenceItem ?: return null
    val routes = (route.parent as? YAMLSequence)?.parent as? YAMLKeyValue ?: return null
    return kind.takeIf { YAMLUtil.getConfigFullName(routes) in ROUTES }
  }

  /** Known names of [kind], or null when the project has no Spring Cloud Gateway. */
  fun names(project: Project, kind: FactoryKind): Set<String>? = CachedValuesManager.getManager(project).getCachedValue(project) {
    val facade = JavaPsiFacade.getInstance(project)
    val scope = GlobalSearchScope.allScope(project)
    val names = FactoryKind.entries.associateWith { k ->
      val base = facade.findClass(k.baseClass, scope) ?: return@associateWith null
      k.builtIn + ClassInheritorsSearch.search(base, scope, true).findAll().mapNotNull { c ->
        c.name?.takeIf { !c.isInterface && it.endsWith(k.suffix) && it != k.suffix }?.removeSuffix(k.suffix)
      }
    }
    CachedValueProvider.Result.create(names, PsiModificationTracker.getInstance(project), ProjectRootManager.getInstance(project))
  }[kind]
}

/** Gateway fails to start with "Unable to find GatewayFilterFactory with name ..." for an unknown predicate or filter. */
class GatewayUnknownFactoryInspection : LocalInspectionTool() {
  override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor = object : YamlPsiElementVisitor() {
    override fun visitScalar(scalar: YAMLScalar) {
      val found = GatewayRoutes.nameIn(scalar) ?: return
      val known = GatewayRoutes.names(scalar.project, found.kind) ?: return
      if (found.name in known) return
      val key = if (found.kind == FactoryKind.FILTER) "gateway.unknown.filter" else "gateway.unknown.predicate"
      holder.registerProblem(scalar, found.range, SpringCloudBundle.message(key, found.name))
    }
  }
}

/** Predicate and filter names in Gateway routes, before the `=` of a shortcut. */
class GatewayYamlCompletionContributor : CompletionContributor() {
  override fun fillCompletionVariants(parameters: CompletionParameters, result: CompletionResultSet) {
    val scalar = PsiTreeUtil.getParentOfType(parameters.position, YAMLScalar::class.java, false) ?: return
    val found = GatewayRoutes.nameIn(scalar) ?: return
    val caret = parameters.offset - scalar.textRange.startOffset
    // The completion copy has a dummy identifier at the caret, so the caret is inside the name being typed.
    if (caret !in found.range.startOffset..found.range.endOffset || scalar.text.substring(0, caret).contains('=')) return
    val names = GatewayRoutes.names(parameters.originalFile.project, found.kind) ?: return
    val prefixed = result.withPrefixMatcher(scalar.text.substring(found.range.startOffset, caret))
    names.sorted().forEach { prefixed.addElement(LookupElementBuilder.create(it)) }
  }
}
