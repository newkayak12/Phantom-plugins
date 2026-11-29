// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.stringhelpers.regex

import com.intellij.psi.PsiExpressionList
import com.intellij.psi.PsiLiteralExpression
import com.intellij.psi.PsiMethodCallExpression
import dev.phantom.stringhelpers.StringHelpersBundle
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** String literals the JDK compiles as a regular expression: the first argument of these Pattern and String methods. */
object RegexTargets {
  private val METHODS = mapOf(
    "java.util.regex.Pattern" to setOf("compile", "matches"),
    "java.lang.String" to setOf("matches", "replaceAll", "replaceFirst", "split"),
  )
  private val NAMES = METHODS.values.flatten().toSet()

  fun isRegex(literal: PsiLiteralExpression): Boolean {
    if (literal.value !is String) return false
    val arguments = literal.parent as? PsiExpressionList ?: return false
    if (arguments.expressions.firstOrNull() != literal) return false
    val call = arguments.parent as? PsiMethodCallExpression ?: return false
    val name = call.methodExpression.referenceName ?: return false
    // The name check keeps resolve off for the many calls that cannot match.
    if (name !in NAMES) return false
    val owner = call.resolveMethod()?.containingClass?.qualifiedName ?: return false
    return METHODS[owner]?.contains(name) == true
  }
}

/** Runs a regular expression the way java.util.regex does and describes the result for the tester popup. */
object RegexCheck {
  private const val MAX_MATCHES = 20
  private const val TIME_LIMIT_MILLIS = 500L

  fun summary(regex: String, sample: String): List<String> {
    val pattern = try {
      Pattern.compile(regex)
    } catch (e: PatternSyntaxException) {
      return listOf(StringHelpersBundle.message("regex.error", e.description, e.index))
    }
    return try {
      val matcher = pattern.matcher(Deadline(sample, System.currentTimeMillis() + TIME_LIMIT_MILLIS))
      val whole = matcher.matches()
      matcher.reset()
      val found = generateSequence { if (matcher.find()) "[" + matcher.group() + "]" else null }.take(MAX_MATCHES).toList()
      listOf(
        StringHelpersBundle.message(if (whole) "regex.result.whole" else "regex.result.not.whole"),
        if (found.isEmpty()) StringHelpersBundle.message("regex.result.none")
        else StringHelpersBundle.message("regex.result.found", found.size, found.joinToString(" ")),
      )
    } catch (_: TimeoutException) {
      listOf(StringHelpersBundle.message("regex.timeout", TIME_LIMIT_MILLIS))
    }
  }

  private class TimeoutException : RuntimeException()

  /**
   * java.util.regex cannot be interrupted, and the popup runs it on the EDT as the user types; reading the input
   * through this sequence stops a catastrophically backtracking expression once the time limit passes.
   */
  private class Deadline(private val text: CharSequence, private val until: Long) : CharSequence {
    override val length get() = text.length

    override fun get(index: Int): Char {
      if (System.currentTimeMillis() > until) throw TimeoutException()
      return text[index]
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = Deadline(text.subSequence(startIndex, endIndex), until)

    override fun toString() = text.toString()
  }
}
