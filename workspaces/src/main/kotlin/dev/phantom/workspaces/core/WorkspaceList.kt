// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces.core

import com.intellij.openapi.util.text.StringUtil

/**
 * A project folder the Projects and Files list knows of: an open project ([key] is its
 * [com.intellij.openapi.project.Project]), a recent one, or a checkout of a repository one of those belongs to (a worktree
 * nobody opened, a main checkout). [repository] is the repository's `.git` directory, shared by its main checkout
 * ([isMain]) and its worktrees. [exists]: its folder was there when it was read, so the EDT need not look.
 */
data class KnownProject(
  val path: String,
  val name: String,
  val repository: String? = null,
  val branch: String? = null,
  val isMain: Boolean = false,
  val key: Any? = null,
  val exists: Boolean = true,
)

/** One line of the list. [isIndented]: a worktree under its main checkout. [key]: the open project, null when not open. */
data class WorkspaceRow(
  val path: String,
  val name: String,
  val location: String,
  val branch: String?,
  val repository: String?,
  val isIndented: Boolean,
  val isMain: Boolean,
  val key: Any?,
  val isCurrent: Boolean,
  val exists: Boolean = true,
) {
  val isOpen: Boolean get() = key != null
}

private const val MAX_LOCATION = 48

/** What the Projects and Files list shows. No UI and no platform state, so it is tested as is. */
object WorkspaceList {
  /**
   * The [known] projects grouped by repository: a repository's main checkout first, its other checkouts indented under it
   * by name; a folder outside git on its own. Groups keep the order their first project has in [known] (open ones first,
   * as the caller lists them). A path known twice counts once, as an open project if it is one. [current] is marked.
   */
  fun rows(known: List<KnownProject>, current: Any?, userHome: String): List<WorkspaceRow> {
    val byPath = LinkedHashMap<String, KnownProject>()
    for (project in known) {
      val seen = byPath[project.path]
      if (seen == null || (seen.key == null && project.key != null)) byPath[project.path] = project
    }
    val groups = LinkedHashMap<Any, MutableList<KnownProject>>()
    for (project in byPath.values) groups.getOrPut(project.repository ?: project.path) { ArrayList() } += project
    return groups.values.flatMap { members ->
      val main = members.firstOrNull { it.isMain }
      val rest = members.filter { it !== main }.sortedBy { it.name.lowercase() }
      listOfNotNull(main).map { row(it, false, current, userHome) } + rest.map { row(it, main != null, current, userHome) }
    }
  }

  /**
   * The [rows] whose name, location or branch contains [query], ignoring case; a worktree that matches keeps its main
   * checkout above it. All of them for a blank query.
   */
  fun filtered(rows: List<WorkspaceRow>, query: String): List<WorkspaceRow> {
    val q = query.trim()
    if (q.isEmpty()) return rows
    fun matches(row: WorkspaceRow) = listOfNotNull(row.name, row.location, row.path, row.branch).any { it.contains(q, ignoreCase = true) }
    val wanted = rows.filter(::matches).mapNotNullTo(HashSet()) { row -> row.repository.takeIf { row.isIndented } }
    return rows.filter { matches(it) || (it.isMain && it.repository in wanted) }
  }

  /**
   * The index to select in [shown] after the list is read again: the row the user had selected ([selectedPath]) while it
   * is still there, otherwise the current project, otherwise none (-1). Reloads come from outside (another window, the IDE
   * coming to front), so they must not move the selection away from what the user picked.
   */
  fun selectionAfterReload(shown: List<WorkspaceRow>, selectedPath: String?): Int {
    val kept = if (selectedPath == null) -1 else shown.indexOfFirst { it.path == selectedPath }
    return if (kept >= 0) kept else shown.indexOfFirst { it.isCurrent }
  }

  /**
   * [rows] as the tree shows them: each row that is not indented with the indented rows (worktrees) that follow it as its
   * children.
   */
  fun groups(rows: List<WorkspaceRow>): List<Pair<WorkspaceRow, List<WorkspaceRow>>> {
    val result = ArrayList<Pair<WorkspaceRow, MutableList<WorkspaceRow>>>()
    for (row in rows) {
      val last = result.lastOrNull()
      if (row.isIndented && last != null) last.second += row else result += row to ArrayList()
    }
    return result
  }

  /** [location] as the list shows it: a long path shortened in the middle, so its start and its folder name stay. */
  fun locationText(location: String): String = StringUtil.shortenPathWithEllipsis(location, MAX_LOCATION, true)

  /** Whether [row] shows its ×: an open project, under the mouse or selected, as the close button of an editor tab. */
  fun showsClose(row: WorkspaceRow, hovered: Boolean, selected: Boolean): Boolean = row.isOpen && (hovered || selected)

  /**
   * The open project a new worktree of [selected]'s repository is made in: [selected] itself when open, else an open
   * checkout of the same repository, the current one first. [current] with nothing selected; null when the selected row
   * is outside git or no checkout of its repository is open, since git4idea only knows repositories of open projects.
   */
  fun worktreeTarget(selected: WorkspaceRow?, rows: List<WorkspaceRow>, current: Any?): Any? {
    if (selected == null) return current
    if (selected.isOpen) return selected.key
    val repository = selected.repository ?: return null
    val open = rows.filter { it.repository == repository && it.isOpen }
    return (open.firstOrNull { it.isCurrent } ?: open.firstOrNull())?.key
  }

  private fun row(project: KnownProject, indented: Boolean, current: Any?, home: String) = WorkspaceRow(
    path = project.path,
    name = project.name,
    location = ProjectTabs.shortened(project.path, home),
    branch = project.branch,
    repository = project.repository,
    isIndented = indented,
    isMain = project.isMain,
    key = project.key,
    isCurrent = project.key != null && project.key == current,
    exists = project.exists,
  )
}
