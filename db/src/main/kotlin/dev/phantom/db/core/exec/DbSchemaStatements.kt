// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.exec

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import dev.phantom.db.core.DbDataSource
import dev.phantom.db.core.dialect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection

/**
 * Recognizes typed statements that move a console session to another schema, so the console's schema switcher can
 * follow them: `USE x`, `SET SCHEMA x`, `SET search_path TO x, ...` and `ALTER SESSION SET CURRENT_SCHEMA = x`.
 */
object DbSchemaStatements {
  private val TOKEN = Regex("""\s*("(?:[^"]|"")*"|`(?:[^`]|``)*`|\[[^\]]*]|'(?:[^']|'')*'|[\w$#.]+|=|,)""")

  /** The schema [sql] switches to, as written (quotes removed); null when it does not switch. For a search path, its first entry. */
  fun target(sql: String): String? {
    val rest = afterKeywords(tokens(sql.trim().removeSuffix(";").trim()) ?: return null) ?: return null
    val name = rest.firstOrNull()?.takeUnless { it == "=" || it == "," } ?: return null
    // a search path is a comma-separated list; anything else after the name is not a plain switch
    if (rest.size > 1 && rest[1] != ",") return null
    return unquote(name).ifEmpty { null }
  }

  /**
   * After [sql] succeeded, points [file]'s schema switcher at the schema it moved the session to. The connection's own
   * answer wins over the typed name: it carries the database's case folding and resolves a search path's first entry.
   */
  internal suspend fun follow(project: Project, dataSource: DbDataSource, connection: Connection, file: VirtualFile, sql: String) {
    val typed = target(sql) ?: return
    val name = withContext(Dispatchers.IO) {
      runCatching { if (switchesCatalog(dataSource.dialect()) { connection.metaData }) connection.catalog else connection.schema }.getOrNull()
    }?.ifEmpty { null } ?: typed
    // invokeLater rather than withContext(EDT): callers may block the EDT on this run while it holds the session lock
    ApplicationManager.getApplication().invokeLater({ DbConsoles.setSchema(project, file, DbSchemaChoice(name)) }, project.disposed)
  }

  /** The tokens after a switching statement's keywords; null when [tokens] is not such a statement. */
  private fun afterKeywords(tokens: List<String>): List<String>? {
    val words = tokens.map { it.uppercase() }
    return when {
      words.size == 2 && words[0] == "USE" -> tokens.drop(1)
      words.getOrNull(0) == "SET" && words.getOrNull(1) == "SCHEMA" -> tokens.drop(2).dropWhile { it == "=" }
      words.getOrNull(0) == "SET" && words.getOrNull(1) == "SEARCH_PATH" -> tokens.drop(2).dropWhile { it == "=" || it.equals("TO", true) }
      words.take(4) == listOf("ALTER", "SESSION", "SET", "CURRENT_SCHEMA") -> tokens.drop(4).dropWhile { it == "=" }
      else -> null
    }
  }

  private fun tokens(sql: String): List<String>? {
    val result = ArrayList<String>()
    var at = 0
    while (at < sql.length) {
      if (sql.substring(at).isBlank()) break
      val match = TOKEN.matchAt(sql, at) ?: return null
      result += match.groupValues[1]
      at = match.range.last + 1
    }
    return result
  }

  private fun unquote(token: String): String = when (token.first()) {
    '"' -> token.substring(1, token.length - 1).replace("\"\"", "\"")
    '`' -> token.substring(1, token.length - 1).replace("``", "`")
    '\'' -> token.substring(1, token.length - 1).replace("''", "'")
    '[' -> token.substring(1, token.length - 1)
    else -> token
  }
}
