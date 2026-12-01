// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.elastic

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.openapi.wm.ToolWindowAnchor
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.*
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.util.ui.JBUI
import dev.phantom.db.core.PhantomDbBundle
import dev.phantom.db.core.ui.DocumentResultView
import dev.phantom.db.core.ui.DocumentSchemaTree
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.Font
import java.net.URI
import javax.swing.DefaultComboBoxModel
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JSplitPane

/** Opens the Elasticsearch tool window, registered on the user's request like the MongoDB one. */
class ElasticConsoleAction : AnAction(), DumbAware {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabledAndVisible = e.project != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val manager = ToolWindowManager.getInstance(project)
    val window = manager.getToolWindow(TOOL_WINDOW_ID) ?: manager.registerToolWindow(TOOL_WINDOW_ID) {
      anchor = ToolWindowAnchor.BOTTOM
      icon = AllIcons.Nodes.DataTables
      canCloseContent = false
      stripeTitle = { PhantomDbBundle.message("elastic.toolwindow") }
    }.also { it.contentManager.addContent(ContentFactory.getInstance().createContent(ElasticConsolePanel(project), null, false)) }
    window.activate(null)
  }

  companion object {
    const val TOOL_WINDOW_ID = "Elasticsearch"
  }
}

private class ElasticConsolePanel(private val project: Project) : JPanel(BorderLayout()) {
  private val connections = ComboBox<ElasticConnection>()
  private val query = JBTextArea("GET /_search\n{\n  \"query\": {\"match_all\": {}}\n}", 8, 80).apply {
    font = Font(Font.MONOSPACED, Font.PLAIN, font.size)
  }
  private val result = DocumentResultView()
  private val status = JBLabel()

  init {
    connections.renderer = SimpleListCellRenderer.create("") { it.toString() }
    reloadConnections(null)
    val top = JPanel(FlowLayout(FlowLayout.LEFT)).apply {
      add(connections)
      add(button("elastic.connection.add") { edit(ElasticConnection()) })
      add(button("elastic.connection.edit") { (connections.selectedItem as? ElasticConnection)?.let(::edit) })
      add(button("elastic.connection.remove") { remove() })
      add(button("elastic.run") { run() })
    }
    val tree = DocumentSchemaTree(project, ::loadIndices, { status.text = it }) { path ->
      query.text = "GET /${path[0]}/_search\n{\n  \"query\": {\"match_all\": {}}\n}"
    }
    val split = JSplitPane(JSplitPane.VERTICAL_SPLIT, JBScrollPane(query), result).apply { resizeWeight = 0.3 }
    add(top, BorderLayout.NORTH)
    add(JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tree, split).apply { resizeWeight = 0.2 }, BorderLayout.CENTER)
    add(status.apply { border = JBUI.Borders.empty(2, 6) }, BorderLayout.SOUTH)
  }

  private fun button(key: String, action: () -> Unit) = JButton(PhantomDbBundle.message(key)).apply { addActionListener { action() } }

  private fun selected(): ElasticConnection? =
    (connections.selectedItem as? ElasticConnection).also { if (it == null) status.text = PhantomDbBundle.message("elastic.connection.none") }

  private fun loadIndices(): (() -> Map<String, List<String>>)? = selected()?.let { connection ->
    { ElasticClient(connection, ElasticConnections.secret(connection.id), ElasticTransport.HTTP).indices().associateWith { emptyList() } }
  }

  private fun reloadConnections(selected: ElasticConnection?) {
    val all = ElasticConnections.getInstance(project).state.connections
    connections.model = DefaultComboBoxModel(all.toTypedArray())
    connections.selectedItem = selected ?: all.firstOrNull()
  }

  private fun edit(connection: ElasticConnection) {
    if (!ElasticConnectionDialog(project, connection).showAndGet()) return
    val all = ElasticConnections.getInstance(project).state.connections
    if (all.none { it.id == connection.id }) all += connection
    reloadConnections(connection)
  }

  private fun remove() {
    val connection = connections.selectedItem as? ElasticConnection ?: return
    ElasticConnections.getInstance(project).state.connections.removeIf { it.id == connection.id }
    ElasticConnections.setSecret(connection.id, null)
    reloadConnections(null)
  }

  private fun run() {
    val connection = selected() ?: return
    val request = try {
      ElasticRequest.parse(query.text)
    }
    catch (e: ElasticQueryException) {
      status.text = e.message
      return
    }
    val title = PhantomDbBundle.message("elastic.running", "${request.method} ${request.path}", connection.toString())
    status.text = title
    object : Task.Backgroundable(project, title, true) {
      private var response: ElasticResponse? = null
      private var millis = 0L

      override fun run(indicator: ProgressIndicator) {
        val start = System.currentTimeMillis()
        response = ElasticClient(connection, ElasticConnections.secret(connection.id), ElasticTransport.HTTP).execute(request)
        millis = System.currentTimeMillis() - start
      }

      override fun onSuccess() {
        val response = response ?: return
        val table = ElasticResult.table(response.body)
        result.show(table.columns, table.rows, ElasticResult.raw(response.body))
        status.text = PhantomDbBundle.message("elastic.status", response.status, table.rows.size, millis)
      }

      override fun onThrowable(error: Throwable) {
        status.text = error.message ?: error.javaClass.simpleName
      }
    }.queue()
  }
}

private class ElasticConnectionDialog(project: Project, private val connection: ElasticConnection) : DialogWrapper(project) {
  private val name = JBTextField(connection.name, 30)
  private val url = JBTextField(connection.url, 40)
  private val auth = ComboBox(ElasticAuth.entries.toTypedArray()).apply {
    selectedItem = connection.auth
    renderer = SimpleListCellRenderer.create("") { PhantomDbBundle.message("elastic.auth." + it.name.lowercase()) }
  }
  private val user = JBTextField(connection.user, 20)
  private val secret = JBPasswordField()

  init {
    title = PhantomDbBundle.message("elastic.connection.dialog.title")
    init()
  }

  override fun createCenterPanel() = panel {
    row(PhantomDbBundle.message("elastic.connection.name")) { cell(name).align(AlignX.FILL) }
    row(PhantomDbBundle.message("elastic.connection.url")) { cell(url).align(AlignX.FILL) }
    row(PhantomDbBundle.message("elastic.connection.auth")) { cell(auth) }
    row(PhantomDbBundle.message("elastic.connection.user")) { cell(user).align(AlignX.FILL) }
    row(PhantomDbBundle.message("elastic.connection.secret")) {
      cell(secret).align(AlignX.FILL).comment(PhantomDbBundle.message("elastic.connection.secret.comment"))
    }
  }

  override fun doValidate(): ValidationInfo? {
    val scheme = runCatching { URI(url.text.trim()).scheme }.getOrNull()
    return if (scheme == "http" || scheme == "https") null else ValidationInfo(PhantomDbBundle.message("elastic.error.url"), url)
  }

  override fun doOKAction() {
    connection.name = name.text.trim()
    connection.url = url.text.trim()
    connection.auth = auth.selectedItem as ElasticAuth
    connection.user = user.text.trim()
    String(secret.password).takeIf { it.isNotEmpty() }?.let { ElasticConnections.setSecret(connection.id, it) }
    super.doOKAction()
  }
}
