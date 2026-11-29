// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core

import com.intellij.lang.PsiBuilder
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet

/**
 * The SELECT statement grammar (#164 PR 3): query expressions with set operations, the select list, FROM with joins,
 * derived tables and table functions, WHERE/GROUP BY/HAVING/ORDER BY/LIMIT, and expressions with precedence.
 *
 * Names keep the leaf elements [SqlLegacyNameMarker] produced ([SqlElements.TABLE_REF], [SqlElements.COLUMN_REF],
 * [SqlElements.ALIAS], ...), now under clause and expression nodes, so resolve, completion and the item-based
 * inspections work unchanged ([SqlElements.STRUCTURE]). It never reports errors: tokens a clause does not expect are
 * skipped up to the next clause keyword, and names among them are still marked as columns, so a half-typed statement
 * keeps completion and navigation. A `WITH` subquery still goes to the legacy marker until CTEs have a grammar.
 */
internal class SqlSelectParser(private val b: PsiBuilder, private val end: Int) {
  fun statement() {
    val statement = b.mark()
    query()
    while (!atEnd) looseUnit()
    statement.done(SqlElements.SELECT_STATEMENT)
  }

  /** Open parentheses around the caret. A `)` with none open is skipped like any unexpected token, as before. */
  private var nesting = 0

  private val atEnd: Boolean get() = b.eof() || b.tokenType in ENDS || b.currentOffset >= end

  /** The end of a clause: the statement or the enclosing parentheses end, or the next clause starts. */
  private val clauseEnd: Boolean get() = atEnd || b.tokenType == SqlTokens.RPAREN && nesting > 0 || word in CLAUSES

  private val word: String? get() = if (b.tokenType == SqlTokens.KEYWORD) b.tokenText!!.uppercase() else null

  /** The current word, keyword or plain name: MySQL and PostgreSQL words like `STRAIGHT_JOIN` are not keywords. */
  private val anyWord: String? get() = if (b.tokenType == SqlTokens.KEYWORD || b.tokenType == SqlTokens.IDENTIFIER) b.tokenText!!.uppercase() else null

  private fun isOperator(vararg texts: String) = b.tokenType == SqlTokens.OPERATOR && b.tokenText in texts

  private fun nextWord(): String? {
    val probe = b.mark()
    b.advanceLexer()
    val result = word
    probe.rollbackTo()
    return result
  }

  private fun startsSubquery() = b.tokenType == SqlTokens.LPAREN && nextWord() in QUERY_STARTS

  private fun query() {
    val query = b.mark()
    arm()
    while (word in SET_OPERATORS) {
      b.advanceLexer()
      if (word == "ALL" || word == "DISTINCT") b.advanceLexer()
      arm()
    }
    query.done(SqlElements.QUERY_EXPRESSION)
    while (true) {
      when (word) {
        "ORDER" -> listClause(SqlElements.ORDER_BY_CLAUSE)
        "LIMIT", "OFFSET", "FETCH" -> listClause(SqlElements.LIMIT_CLAUSE)
        "FOR", "LOCK" -> locking()
        "INTO" -> into()
        else -> return
      }
    }
  }

  private fun arm() {
    when {
      startsSubquery() -> subquery()
      word == "SELECT" -> querySpec()
    }
  }

  private fun querySpec() {
    val spec = b.mark()
    selectClause()
    while (true) {
      when (word) {
        "FROM" -> from()
        "WHERE" -> listClause(SqlElements.WHERE_CLAUSE)
        "GROUP" -> listClause(SqlElements.GROUP_BY_CLAUSE)
        "HAVING" -> listClause(SqlElements.HAVING_CLAUSE)
        "WINDOW" -> window()
        "INTO" -> into()
        else -> break
      }
    }
    spec.done(SqlElements.QUERY_SPEC)
  }

  /** `( query )`; a `WITH` inside is left to the legacy marker until CTEs have a grammar. */
  private fun subquery() {
    val subquery = b.mark()
    open()
    if (word == "WITH") SqlLegacyNameMarker.markParenthesized(b, end)
    else {
      query()
      while (!atEnd && b.tokenType != SqlTokens.RPAREN) looseUnit()
    }
    close()
    subquery.done(SqlElements.SUBQUERY)
  }

  private fun selectClause() {
    val clause = b.mark()
    b.advanceLexer()
    while (word == "DISTINCT" || word == "ALL" || anyWord == "DISTINCTROW") b.advanceLexer()
    while (!clauseEnd) {
      if (b.tokenType == SqlTokens.COMMA) {
        b.advanceLexer()
        continue
      }
      // A bare `*` stays a token of the clause, after SELECT or a comma, as "Expand *" expects
      if (isOperator("*")) {
        b.advanceLexer()
        continue
      }
      val item = b.mark()
      if (!expression()) {
        item.drop()
        skipUnit()
        continue
      }
      if (word == "AS") {
        b.advanceLexer()
        if (b.tokenType in SqlTokens.NAMES) single(SqlElements.COLUMN_ALIAS)
      }
      else if (b.tokenType in SqlTokens.NAMES && b.lookAhead(1) != SqlTokens.LPAREN && b.lookAhead(1) != SqlTokens.DOT) {
        single(SqlElements.COLUMN_ALIAS)
      }
      item.done(SqlElements.SELECT_ITEM)
    }
    clause.done(SqlElements.SELECT_CLAUSE)
  }

  private fun from() {
    val clause = b.mark()
    b.advanceLexer()
    var expectTable = true
    while (!clauseEnd) {
      when {
        b.tokenType == SqlTokens.COMMA -> {
          b.advanceLexer()
          expectTable = true
        }
        (expectTable || joinStart()) && tableExpression() -> expectTable = false
        else -> skipUnit() // index hints and the like
      }
    }
    clause.done(SqlElements.FROM_CLAUSE)
  }

  private fun joinStart(): Boolean = anyWord in JOIN_WORDS

  /** A table, derived table or table function followed by joins; a join without a left side while typing. */
  private fun tableExpression(): Boolean {
    var marker = b.mark()
    if (!tablePrimary() && !joinStart()) {
      marker.drop()
      return false
    }
    while (joinStart()) {
      while (joinStart() && anyWord != "JOIN" && anyWord != "STRAIGHT_JOIN") b.advanceLexer()
      if (anyWord == "JOIN" || anyWord == "STRAIGHT_JOIN") b.advanceLexer()
      tablePrimary()
      when (word) {
        "ON" -> {
          b.advanceLexer()
          expression()
        }
        "USING" -> {
          b.advanceLexer()
          if (b.tokenType == SqlTokens.LPAREN) looseParen()
        }
      }
      marker.done(SqlElements.JOIN_EXPR)
      marker = marker.precede()
    }
    marker.drop()
    return true
  }

  private fun tablePrimary(): Boolean {
    val marker = b.mark()
    if (word == "LATERAL") b.advanceLexer()
    when {
      startsSubquery() -> {
        subquery()
        alias()
        marker.done(SqlElements.DERIVED_TABLE)
      }
      b.tokenType == SqlTokens.LPAREN -> {
        open()
        while (!atEnd && b.tokenType != SqlTokens.RPAREN) {
          if (b.tokenType == SqlTokens.COMMA || !tableExpression()) skipUnit()
        }
        close()
        alias()
        marker.done(SqlElements.TABLE_EXPR)
      }
      b.tokenType in SqlTokens.NAMES && !joinStart() -> {
        val chain = probeChain()
        if (chain.call) {
          skipChain(chain)
          arguments()
          alias()
          marker.done(SqlElements.TABLE_FUNCTION)
        }
        else {
          val ref = b.mark()
          skipChain(chain)
          ref.done(SqlElements.TABLE_REF)
          alias()
          marker.done(SqlElements.TABLE_EXPR)
        }
      }
      else -> {
        marker.rollbackTo()
        return false
      }
    }
    return true
  }

  /** `AS? alias` after a table or derived table, with an optional column list. */
  private fun alias() {
    if (word == "AS") b.advanceLexer()
    if (b.tokenType in SqlTokens.NAMES && !joinStart() && b.lookAhead(1) != SqlTokens.DOT && b.lookAhead(1) != SqlTokens.LPAREN) {
      single(SqlElements.ALIAS)
      if (b.tokenType == SqlTokens.LPAREN) looseParen()
    }
  }

  /** WHERE, GROUP BY, HAVING, ORDER BY, LIMIT and the like: the keywords, then expressions up to the next clause. */
  private fun listClause(type: IElementType) {
    val clause = b.mark()
    b.advanceLexer()
    if (word == "BY") b.advanceLexer()
    while (!clauseEnd) if (b.tokenType == SqlTokens.COMMA) b.advanceLexer() else looseUnit()
    clause.done(type)
  }

  /** `FOR UPDATE [OF t] [NOWAIT | SKIP LOCKED]`, `LOCK IN SHARE MODE`: words, not columns. */
  private fun locking() {
    val clause = b.mark()
    b.advanceLexer()
    while (!clauseEnd) b.advanceLexer()
    clause.done(SqlElements.LOCKING_CLAUSE)
  }

  /** `WINDOW w AS (...)`: the window names are not columns. */
  private fun window() {
    val clause = b.mark()
    b.advanceLexer()
    while (!clauseEnd) if (b.tokenType == SqlTokens.LPAREN) looseParen() else b.advanceLexer()
    clause.done(SqlElements.WINDOW_CLAUSE)
  }

  /** `INTO t` (PostgreSQL, H2) or `INTO @a, @b` (MySQL). */
  private fun into() {
    val clause = b.mark()
    b.advanceLexer()
    while (!clauseEnd) {
      if (b.tokenType in SqlTokens.NAMES) {
        val ref = b.mark()
        skipChain(probeChain())
        ref.done(SqlElements.TABLE_REF)
      }
      else skipUnit()
    }
    clause.done(SqlElements.INTO_CLAUSE)
  }

  // Expressions, lowest precedence first

  fun expression(): Boolean = binary(::and) { word == "OR" }

  private fun and(): Boolean = binary(::not) { word == "AND" }

  private fun not(): Boolean {
    if (word != "NOT") return predicate()
    val marker = b.mark()
    b.advanceLexer()
    not()
    marker.done(SqlElements.UNARY_EXPR)
    return true
  }

  private fun predicate(): Boolean {
    var marker = b.mark()
    if (!bitwise()) {
      marker.drop()
      return false
    }
    while (true) {
      val negated = word == "NOT" && nextWord() in NEGATABLE
      val op = if (negated) nextWord() else word
      val type = when {
        b.tokenType == SqlTokens.OPERATOR && b.tokenText in COMPARISONS -> {
          b.advanceLexer()
          bitwise()
          SqlElements.BINARY_EXPR
        }
        op == "IN" -> {
          if (negated) b.advanceLexer()
          b.advanceLexer()
          if (startsSubquery()) subquery() else bitwise()
          SqlElements.IN_EXPR
        }
        op == "BETWEEN" -> {
          if (negated) b.advanceLexer()
          b.advanceLexer()
          bitwise()
          if (word == "AND") b.advanceLexer()
          bitwise()
          SqlElements.BETWEEN_EXPR
        }
        op in LIKES || !negated && anyWord in LIKE_WORDS -> {
          if (negated) b.advanceLexer()
          b.advanceLexer()
          if (anyWord == "TO") b.advanceLexer() // SIMILAR TO
          bitwise()
          if (anyWord == "ESCAPE") {
            b.advanceLexer()
            bitwise()
          }
          SqlElements.LIKE_EXPR
        }
        word == "IS" -> {
          b.advanceLexer()
          if (word == "NOT") b.advanceLexer()
          if (word == "DISTINCT") {
            b.advanceLexer()
            if (word == "FROM") b.advanceLexer()
            bitwise()
          }
          else if (b.tokenType == SqlTokens.KEYWORD || b.tokenType == SqlTokens.IDENTIFIER) b.advanceLexer() // NULL, TRUE, UNKNOWN
          SqlElements.IS_EXPR
        }
        else -> null
      }
      if (type == null) break
      marker.done(type)
      marker = marker.precede()
    }
    marker.drop()
    return true
  }

  private fun bitwise(): Boolean = binary(::additive) {
    b.tokenType == SqlTokens.OPERATOR && b.tokenText !in COMPARISONS && b.tokenText !in ADDITIVE && b.tokenText !in MULTIPLICATIVE &&
    b.tokenText != "::"
  }

  private fun additive(): Boolean = binary(::multiplicative) { isOperator(*ADDITIVE) }

  private fun multiplicative(): Boolean = binary(::unary) { isOperator(*MULTIPLICATIVE) }

  private inline fun binary(operand: () -> Boolean, isOperator: () -> Boolean): Boolean {
    var marker = b.mark()
    if (!operand()) {
      marker.drop()
      return false
    }
    while (isOperator()) {
      b.advanceLexer()
      operand()
      marker.done(SqlElements.BINARY_EXPR)
      marker = marker.precede()
    }
    marker.drop()
    return true
  }

  private fun unary(): Boolean {
    if (isOperator("-", "+", "~", "!") || word == "BINARY") {
      val marker = b.mark()
      b.advanceLexer()
      unary()
      marker.done(SqlElements.UNARY_EXPR)
      return true
    }
    if (word == "INTERVAL") {
      val marker = b.mark()
      b.advanceLexer()
      postfix()
      if (anyWord?.matches(INTERVAL_UNIT) == true) b.advanceLexer()
      marker.done(SqlElements.UNARY_EXPR)
      return true
    }
    return postfix()
  }

  /** `x::type` and `x COLLATE name`. */
  private fun postfix(): Boolean {
    var marker = b.mark()
    if (!primary()) {
      marker.drop()
      return false
    }
    while (true) {
      when {
        isOperator("::") -> {
          b.advanceLexer()
          typeName()
          marker.done(SqlElements.CAST_EXPR)
        }
        word == "COLLATE" -> {
          b.advanceLexer()
          if (b.tokenType in SqlTokens.NAMES || b.tokenType == SqlTokens.STRING) b.advanceLexer()
          marker.done(SqlElements.UNARY_EXPR)
        }
        else -> break
      }
      marker = marker.precede()
    }
    marker.drop()
    return true
  }

  /** A type after `::` or `AS` in CAST: not a column. `varchar(10)`, `pg_catalog.int4`, `timestamp`. */
  private fun typeName() {
    if (b.tokenType !in SqlTokens.NAMES && b.tokenType != SqlTokens.KEYWORD) return
    b.advanceLexer()
    while (b.tokenType == SqlTokens.DOT) {
      b.advanceLexer()
      if (b.tokenType in SqlTokens.NAMES || b.tokenType == SqlTokens.KEYWORD) b.advanceLexer()
    }
    if (b.tokenType == SqlTokens.LPAREN) skipBalanced()
  }

  private fun primary(): Boolean {
    val type = b.tokenType
    val word = word
    when {
      type == SqlTokens.NUMBER || type == SqlTokens.STRING -> single(SqlElements.LITERAL)
      type == SqlTokens.PARAMETER -> b.advanceLexer()
      type == SqlTokens.LPAREN -> if (startsSubquery()) subquery() else parenthesized()
      type in SqlTokens.NAMES -> name()
      word == null -> return false
      word in LITERAL_WORDS && b.lookAhead(1) != SqlTokens.LPAREN -> single(SqlElements.LITERAL)
      word in TYPED_LITERALS && b.lookAhead(1) == SqlTokens.STRING -> {
        val literal = b.mark()
        b.advanceLexer()
        b.advanceLexer()
        literal.done(SqlElements.LITERAL)
      }
      word == "CASE" -> case()
      word == "EXISTS" || (word in QUANTIFIERS && b.lookAhead(1) == SqlTokens.LPAREN) -> {
        val marker = b.mark()
        b.advanceLexer()
        if (b.tokenType == SqlTokens.LPAREN) primary()
        marker.done(if (word == "EXISTS") SqlElements.EXISTS_EXPR else SqlElements.UNARY_EXPR)
      }
      b.lookAhead(1) == SqlTokens.LPAREN && word !in NOT_CALLABLE -> {
        val call = b.mark()
        b.advanceLexer()
        callRest()
        call.done(if (word == "CAST" || word == "CONVERT") SqlElements.CAST_EXPR else SqlElements.CALL_EXPR)
      }
      else -> return false
    }
    return true
  }

  /** `( expr )` or a row `(a, b)`. */
  private fun parenthesized() {
    val marker = b.mark()
    open()
    while (!atEnd && b.tokenType != SqlTokens.RPAREN) if (b.tokenType == SqlTokens.COMMA) b.advanceLexer() else looseUnit()
    close()
    marker.done(SqlElements.PAREN_EXPR)
  }

  private fun case() {
    val marker = b.mark()
    b.advanceLexer()
    while (!atEnd && b.tokenType != SqlTokens.RPAREN) {
      when (word) {
        "END" -> {
          b.advanceLexer()
          break
        }
        "WHEN", "THEN", "ELSE" -> b.advanceLexer()
        in CLAUSES -> break
        else -> looseUnit()
      }
    }
    marker.done(SqlElements.CASE_EXPR)
  }

  /** A dotted chain: a column, `t.*`, or a call `f(...)`, `s.f(...)`. */
  private fun name() {
    val chain = probeChain()
    if (chain.call) {
      val call = b.mark()
      skipChain(chain)
      callRest()
      call.done(SqlElements.CALL_EXPR)
      return
    }
    // `x` → COLUMN(x); `t.x` → COLUMN(QUALIFIER(t) . x); `t.*` → QUALIFIER(t) . *, as SqlLegacyNameMarker marks them
    val column = if (chain.star) null else b.mark()
    val qualifierNames = if (chain.star) chain.names else chain.names - 1
    if (qualifierNames > 0) {
      val qualifier = b.mark()
      b.advanceLexer()
      repeat(qualifierNames - 1) {
        b.advanceLexer()
        b.advanceLexer()
      }
      qualifier.done(SqlElements.QUALIFIER)
      b.advanceLexer() // the dot
    }
    b.advanceLexer() // the column name, or `*`
    column?.done(SqlElements.COLUMN_REF)
  }

  /** The argument list after a function name, or `(SELECT ...)` as in `ARRAY(SELECT ...)`, then OVER and FILTER. */
  private fun callRest() {
    if (startsSubquery()) subquery() else arguments()
    while (true) {
      when {
        word == "OVER" -> {
          b.advanceLexer()
          if (b.tokenType == SqlTokens.LPAREN) looseParen() else if (b.tokenType in SqlTokens.NAMES) b.advanceLexer()
        }
        anyWord == "FILTER" && b.lookAhead(1) == SqlTokens.LPAREN -> {
          b.advanceLexer()
          looseParen()
        }
        anyWord == "WITHIN" && b.lookAhead(1) == SqlTokens.KEYWORD -> {
          b.advanceLexer()
          b.advanceLexer()
          if (b.tokenType == SqlTokens.LPAREN) looseParen()
        }
        else -> return
      }
    }
  }

  private fun arguments() {
    val list = b.mark()
    open()
    if (word == "DISTINCT" || word == "ALL") b.advanceLexer()
    while (!atEnd && b.tokenType != SqlTokens.RPAREN) {
      when {
        b.tokenType == SqlTokens.COMMA || isOperator("*") -> b.advanceLexer()
        word == "AS" -> {
          b.advanceLexer()
          typeName()
        }
        else -> looseUnit()
      }
    }
    close()
    list.done(SqlElements.ARGUMENT_LIST)
  }

  // Recovery

  /** An expression, else one skipped token or parenthesized group. */
  private fun looseUnit() {
    if (!expression()) skipUnit()
  }

  /** Skips a token without marking it; parentheses still get their names marked. */
  private fun skipUnit() {
    if (b.tokenType == SqlTokens.LPAREN) looseParen() else b.advanceLexer()
  }

  /** A parenthesized group whose names are columns, or a subquery. */
  private fun looseParen() {
    if (startsSubquery()) {
      subquery()
      return
    }
    open()
    while (!atEnd && b.tokenType != SqlTokens.RPAREN) looseUnit()
    close()
  }

  private fun open() {
    b.advanceLexer()
    nesting++
  }

  private fun close() {
    nesting--
    if (b.tokenType == SqlTokens.RPAREN) b.advanceLexer()
  }

  private fun skipBalanced() {
    var depth = 0
    while (!atEnd) {
      if (b.tokenType == SqlTokens.LPAREN) depth++
      if (b.tokenType == SqlTokens.RPAREN) depth--
      b.advanceLexer()
      if (depth <= 0) return
    }
  }

  private fun single(type: IElementType) {
    val marker = b.mark()
    b.advanceLexer()
    marker.done(type)
  }

  private class Chain(val names: Int, val star: Boolean, val call: Boolean)

  /** Looks at the dotted chain at the caret without consuming it. A keyword after a dot is a name (`t.type`). */
  private fun probeChain(): Chain {
    val probe = b.mark()
    var names = 1
    var star = false
    b.advanceLexer()
    while (b.tokenType == SqlTokens.DOT) {
      b.advanceLexer()
      val t = b.tokenType
      if (t in SqlTokens.NAMES || t == SqlTokens.KEYWORD) {
        b.advanceLexer()
        names++
      }
      else {
        if (t == SqlTokens.OPERATOR && b.tokenText == "*") star = true
        break
      }
    }
    val call = !star && b.tokenType == SqlTokens.LPAREN
    probe.rollbackTo()
    return Chain(names, star, call)
  }

  private fun skipChain(chain: Chain) {
    b.advanceLexer()
    repeat(chain.names - 1) {
      b.advanceLexer()
      b.advanceLexer()
    }
    if (chain.star) {
      b.advanceLexer()
      b.advanceLexer()
    }
  }

  private companion object {
    val ENDS = TokenSet.create(SqlTokens.SEMICOLON, SqlTokens.DELIMITER, SqlTokens.DELIMITER_COMMAND)
    val QUERY_STARTS = setOf("SELECT", "WITH")
    val SET_OPERATORS = setOf("UNION", "EXCEPT", "INTERSECT", "MINUS")
    val CLAUSES = SET_OPERATORS + setOf("FROM", "WHERE", "GROUP", "HAVING", "WINDOW", "ORDER", "LIMIT", "OFFSET", "FETCH", "FOR", "LOCK", "INTO")
    val JOIN_WORDS = setOf("JOIN", "INNER", "LEFT", "RIGHT", "FULL", "CROSS", "NATURAL", "OUTER", "STRAIGHT_JOIN")
    val COMPARISONS = arrayOf("=", "==", "<>", "!=", "<", ">", "<=", ">=", "<=>")
    val ADDITIVE = arrayOf("+", "-", "||")
    val MULTIPLICATIVE = arrayOf("*", "/", "%")
    val NEGATABLE = setOf("IN", "BETWEEN", "LIKE", "ILIKE")
    val LIKES = setOf("LIKE", "ILIKE")
    /** Not keywords in [SqlTokens.KEYWORDS], so they come as identifiers. */
    val LIKE_WORDS = setOf("REGEXP", "RLIKE", "SIMILAR")
    val LITERAL_WORDS = setOf("NULL", "TRUE", "FALSE", "CURRENT_DATE", "CURRENT_TIME", "CURRENT_TIMESTAMP", "CURRENT_USER")
    val TYPED_LITERALS = setOf("DATE", "TIME", "TIMESTAMP", "INTERVAL")
    val QUANTIFIERS = setOf("ANY", "ALL", "SOME")
    val NOT_CALLABLE = CLAUSES + QUERY_STARTS + setOf(
      "IN", "EXISTS", "VALUES", "AND", "OR", "NOT", "ON", "USING", "AS", "IS", "LIKE", "ILIKE", "BETWEEN", "OVER", "JOIN", "WHEN",
      "THEN", "ELSE", "END", "CASE", "DISTINCT", "SELECT",
    )
    val INTERVAL_UNIT = Regex("(YEAR|MONTH|WEEK|DAY|HOUR|MINUTE|SECOND|MICROSECOND|QUARTER)S?(_[A-Z]+)?")
  }
}
