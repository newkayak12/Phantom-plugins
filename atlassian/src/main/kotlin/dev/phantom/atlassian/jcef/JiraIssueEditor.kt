// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.jcef

import com.google.gson.JsonParser
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.ui.jcef.JBCefJSQuery
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.AtlassianText
import dev.phantom.atlassian.JiraRenderedIssue
import dev.phantom.atlassian.JiraTransition
import dev.phantom.atlassian.ui.JiraIssueFile
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel

class JiraIssueEditorProvider : FileEditorProvider, DumbAware {
  override fun accept(project: Project, file: VirtualFile): Boolean = file is JiraIssueFile

  override fun createEditor(project: Project, file: VirtualFile): FileEditor = JiraIssueEditor(project, file as JiraIssueFile)

  override fun getEditorTypeId(): String = "dev.phantom.atlassian.jira.issue"

  override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.HIDE_DEFAULT_EDITOR
}

/**
 * A Jira issue as on the site: fields, the description as Jira renders it, the comments below it and the status history.
 * Transition changes the status; Edit description and Comment turn the tab into an editor ([EditableAdf]) until Save or Cancel.
 */
class JiraIssueEditor(project: Project, private val issue: JiraIssueFile) : AtlassianHtmlEditor(project, issue) {
  private val settings get() = AtlassianSettings.getInstance()
  // set in toolbar(), which the base class calls from its constructor, before this class's initializers run
  private lateinit var transition: JButton
  private lateinit var viewButtons: List<JButton>
  private lateinit var editButtons: List<JButton>
  private lateinit var save: JButton

  /** What the tab edits now, or null when it shows the issue. */
  private var mode: Mode? = null
  private var query: JBCefJSQuery? = null
  @Volatile private var draft: EditableAdf? = null

  private enum class Mode { DESCRIPTION, COMMENT }

  override fun fetch(): Rendered {
    val client = settings.jira()
    when (mode) {
      Mode.DESCRIPTION -> {
        val (summary, description) = client.editable(issue.key)
        val (html, adf) = EditableAdf.of(description)
        draft = adf
        return Rendered(document(issue.key, editor(summary, html, adf = true)), summary)
      }
      Mode.COMMENT -> {
        draft = EditableAdf.of(null).second
        val heading = "<h3>${escape(AtlassianBundle.message("jira.comment.prompt", issue.key))}</h3>"
        return Rendered(document(issue.key, heading + editor(null, "<p><br></p>", adf = true)), "")
      }
      null -> Unit
    }
    val found = client.rendered(issue.key)
    val inline = { html: String -> settings.confluence().inlineImages(html, site()) }
    val withImages = found.copy(
      descriptionHtml = inline(found.descriptionHtml),
      comments = found.comments.map { it.copy(html = inline(it.html)) },
    )
    return Rendered(document("${found.issue.key} ${found.issue.summary}", body(withImages)), AtlassianText.fromHtml(body(withImages)))
  }

  override fun toolbar(): JComponent = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply {
    transition = JButton(AtlassianBundle.message("jira.transition")).apply { addActionListener { chooseTransition() } }
    viewButtons = listOf(
      transition,
      JButton(AtlassianBundle.message("jira.edit.description")).apply { addActionListener { startEditing(Mode.DESCRIPTION) } },
      JButton(AtlassianBundle.message("jira.comment")).apply { addActionListener { startEditing(Mode.COMMENT) } },
      JButton(AtlassianBundle.message("jira.refresh")).apply { addActionListener { reload() } },
      JButton(AtlassianBundle.message("action.open.browser")).apply { addActionListener { BrowserUtil.browse("${site()}/browse/${issue.key}") } },
    )
    save = JButton(AtlassianBundle.message("confluence.edit.save")).apply { addActionListener { requestSave() } }
    editButtons = listOf(save, JButton(AtlassianBundle.message("confluence.edit.cancel")).apply { addActionListener { stopEditing() } })
    (viewButtons + editButtons).forEach(::add)
    buttons()
  }

  override fun browserCreated(browser: JBCefBrowser) {
    // the query has to exist before the page loads, or the page gets no function to call it
    query = JBCefJSQuery.create(browser).also {
      Disposer.register(this, it)
      it.addHandler { json -> saved(json); null }
    }
  }

  private fun startEditing(to: Mode) {
    mode = to
    buttons()
    reload()
  }

  private fun stopEditing() {
    mode = null
    draft = null
    buttons()
    reload()
  }

  private fun buttons() {
    viewButtons.forEach { it.isVisible = mode == null }
    editButtons.forEach { it.isVisible = mode != null }
  }

  /** Asks the page for the edited title and body; [saved] gets them. */
  private fun requestSave() {
    val call = query?.inject("json") ?: return
    save.isEnabled = false
    run("(function(){ var json = window.phantomAdf(); $call })();")
  }

  private fun saved(json: String) {
    val adf = draft ?: return
    val editing = mode ?: return
    val edited = JsonParser.parseString(json).asJsonObject
    val doc = adf.restore(edited.getAsJsonObject("body"))
    val summary = edited.get("title").asString.trim()
    background({
      when (editing) {
        Mode.DESCRIPTION -> settings.jira().update(issue.key, summary.ifEmpty { issue.key }, doc)
        Mode.COMMENT -> settings.jira().addComment(issue.key, doc)
      }
    }, failed = { save.isEnabled = true }) {
      save.isEnabled = true
      stopEditing()
    }
  }

  private fun chooseTransition() {
    background({ settings.jira().transitions(issue.key) }) { list ->
      JBPopupFactory.getInstance().createPopupChooserBuilder(list)
        .setTitle(AtlassianBundle.message("jira.transition.title", issue.key))
        .setRenderer(SimpleListCellRenderer.create("") { t: JiraTransition -> "${t.name}  →  ${t.to.orEmpty()}" })
        .setItemChosenCallback { t -> background({ settings.jira().transition(issue.key, t.id) }) { reload() } }
        .createPopup().showUnderneathOf(transition)
    }
  }

  /** [work] off the EDT, then [done] on it; a failure is shown in a dialog. */
  private fun <T> background(work: () -> T, failed: () -> Unit = {}, done: (T) -> Unit) {
    ApplicationManager.getApplication().executeOnPooledThread {
      val result = runCatching(work)
      ApplicationManager.getApplication().invokeLater({
        result.fold(done) {
          failed()
          Messages.showErrorDialog(project, it.message ?: it.toString(), AtlassianBundle.message("tab.jira"))
        }
      }, ModalityState.any()) { project.isDisposed }
    }
  }

  override fun getName(): String = AtlassianBundle.message("tab.jira")

  companion object {
    /** Pure: the issue page's body. */
    fun body(d: JiraRenderedIssue): String = buildString {
      val i = d.issue
      append("<div style=\"opacity:.65\">").append(escape(listOfNotNull(i.type, i.key).joinToString(" · "))).append("</div>")
      append("<h1>").append(escape(i.summary)).append("</h1>")
      append("<table class=\"meta\">")
      row(AtlassianBundle.message("jira.column.status"), "<span class=\"lozenge\">${escape(i.status)}</span>")
      row(AtlassianBundle.message("jira.column.assignee"), escape(i.assignee ?: AtlassianBundle.message("jira.unassigned")))
      d.reporter?.let { row(AtlassianBundle.message("jira.reporter"), escape(it)) }
      i.priority?.let { row(AtlassianBundle.message("jira.priority"), escape(it)) }
      if (d.labels.isNotEmpty()) row(AtlassianBundle.message("jira.labels"), d.labels.joinToString(" ") { "<span class=\"lozenge\">${escape(it)}</span>" })
      d.created?.let { row(AtlassianBundle.message("jira.created"), escape(time(it))) }
      i.updated?.let { row(AtlassianBundle.message("jira.column.updated"), escape(time(it))) }
      append("</table>")
      if (d.details.isNotEmpty()) {
        append("<details open><summary><b>").append(AtlassianBundle.message("jira.details")).append("</b></summary><table class=\"meta\">")
        d.details.forEach { (name, value) -> row(name, escape(value)) }
        append("</table></details>")
      }
      append("<h3>").append(AtlassianBundle.message("jira.description")).append("</h3>")
      append(d.descriptionHtml.ifBlank { "<p style=\"opacity:.6\">${AtlassianBundle.message("jira.description.none")}</p>" })
      append("<h3>").append(AtlassianBundle.message("jira.comments", d.comments.size)).append("</h3>")
      d.comments.forEach { c ->
        append("<div class=\"comment\"><span class=\"who\">").append(escape(c.author.orEmpty())).append("</span>")
        append("<span class=\"when\">").append(escape(time(c.created))).append("</span>").append(c.html).append("</div>")
      }
      append("<h3>").append(AtlassianBundle.message("jira.history")).append("</h3>")
      if (d.statusHistory.isEmpty()) append("<p style=\"opacity:.6\">").append(AtlassianBundle.message("jira.history.none")).append("</p>")
      else {
        append("<ul>")
        d.statusHistory.forEach { h ->
          append("<li>").append(escape("${time(h.at)}  ${h.from.orEmpty()} → ${h.to.orEmpty()}  (${h.author.orEmpty()})")).append("</li>")
        }
        append("</ul>")
      }
    }

    private fun StringBuilder.row(name: String, html: String) {
      append("<tr><td>").append(escape(name)).append("</td><td>").append(html).append("</td></tr>")
    }

    private fun time(iso: String) = iso.take(16).replace('T', ' ')
  }
}
