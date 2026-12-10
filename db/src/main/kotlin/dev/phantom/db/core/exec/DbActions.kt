// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.exec

import com.intellij.execution.Location
import dev.phantom.db.core.dialect
import com.intellij.execution.lineMarker.RunLineMarkerContributor
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.*
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import dev.phantom.db.core.*
import dev.phantom.db.core.PhantomDbIcons
import java.util.function.Function
import javax.swing.JComponent

/** ▶ on the first token of each statement, once the project has a data source. */
class SqlRunLineMarkerContributor : RunLineMarkerContributor() {
  override fun getInfo(element: PsiElement): Info? {
    if (element.firstChild != null) return null
    // A SELECT's first token sits under its clause nodes (SqlSelectParser), not directly under the statement
    val statement = PsiTreeUtil.getParentOfType(element, SqlStatement::class.java) ?: return null
    if (PsiTreeUtil.getDeepestFirst(statement) != element || statement.executableText.isEmpty()) return null
    if (DbDataSourceService.getInstance(element.project).dataSources.isEmpty()) return null
    val action = ActionManager.getInstance().getAction(RUN_ACTION_ID) ?: return null
    return Info(AllIcons.Actions.Execute, arrayOf(action)) { PhantomDbBundle.message("db.action.run.text") }
  }

  override fun isDumbAware(): Boolean = true

  companion object {
    const val RUN_ACTION_ID: String = "PhantomDb.RunStatement"
  }
}

/** Runs the selection (split into statements), else the statement at the gutter icon or caret. */
class SqlRunStatementAction : DumbAwareAction() {
  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

  // a caret between statements keeps the action enabled: it then offers the statements around the caret
  override fun update(e: AnActionEvent) {
    val file = e.getData(CommonDataKeys.PSI_FILE) as? SqlFile
    e.presentation.isEnabledAndVisible = file != null && (statements(e).isNotEmpty() || file.statements.any { it.executableText.isNotEmpty() })
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val sqlFile = e.getData(CommonDataKeys.PSI_FILE) as? SqlFile ?: return
    val file = sqlFile.virtualFile ?: return
    val owner = e.getData(PlatformCoreDataKeys.CONTEXT_COMPONENT)
    val statements = statements(e)
    if (statements.isNotEmpty()) return DbRunner.run(project, file, statements, owner)
    val editor = e.getData(CommonDataKeys.EDITOR) ?: return
    val choices = around(sqlFile, editor.caretModel.offset)
    if (choices.isEmpty()) return
    val step = object : com.intellij.openapi.ui.popup.util.BaseListPopupStep<String>(PhantomDbBundle.message("db.run.choose.statement"), choices) {
      override fun getTextFor(value: String): String = SqlSafety.preview(value)
      override fun onChosen(selectedValue: String, finalChoice: Boolean): com.intellij.openapi.ui.popup.PopupStep<*>? = doFinalStep {
        DbRunner.run(project, file, listOf(selectedValue), owner)
      }
    }
    com.intellij.openapi.ui.popup.JBPopupFactory.getInstance().createListPopup(step).showInBestPositionFor(editor)
  }

  companion object {
    /** The statements before and after a caret that sits between them, nearest first in reading order. */
    fun around(file: SqlFile, offset: Int): List<String> {
      val all = file.statements.filter { it.executableText.isNotEmpty() }
      return listOfNotNull(all.lastOrNull { it.textRange.endOffset <= offset }, all.firstOrNull { it.textRange.startOffset >= offset })
        .mapNotNull { SqlStatements.part(it) }.distinct()
    }
  }

  private fun statements(e: AnActionEvent): List<String> {
    val file = e.getData(CommonDataKeys.PSI_FILE) as? SqlFile ?: return emptyList()
    e.getData(Location.DATA_KEY)?.psiElement?.let { element ->
      return listOfNotNull(PsiTreeUtil.getParentOfType(element, SqlStatement::class.java, false)?.let { SqlStatements.part(it) })
    }
    val editor = e.getData(CommonDataKeys.EDITOR) ?: return emptyList()
    val selection = editor.selectionModel
    if (selection.hasSelection()) return SqlStatements.split(selection.selectedText.orEmpty())
    return listOfNotNull(file.executableAt(editor.caretModel.offset))
  }
}

class SqlSelectDataSourceAction : DumbAwareAction() {
  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    val file = (e.getData(CommonDataKeys.PSI_FILE) as? SqlFile)?.virtualFile
    val project = e.project
    e.presentation.isEnabledAndVisible = file != null && project != null && (!DbConsoles.isConsole(file) || DbConsoles.isOrphan(project, file)) &&
                                         DbDataSourceService.getInstance(project).dataSources.isNotEmpty()
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val file = (e.getData(CommonDataKeys.PSI_FILE) as? SqlFile)?.virtualFile ?: return
    DbRunner.chooseDataSource(project, file, e.getData(PlatformCoreDataKeys.CONTEXT_COMPONENT)) {}
  }
}

/** The schema a `.sql` file or console runs in and resolves unqualified names against. */
/** Choose Session: which connection the console runs in, when its data source is not in single session mode. */
class SqlSelectSessionAction : DumbAwareAction() {
  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    val file = (e.getData(CommonDataKeys.PSI_FILE) as? SqlFile)?.virtualFile
    val project = e.project
    val ds = if (file != null && project != null) DbConsoles.dataSourceFor(project, file) else null
    e.presentation.isVisible = ds != null
    e.presentation.isEnabled = ds != null && !ds.singleSession && !ds.manualCommit
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val file = (e.getData(CommonDataKeys.PSI_FILE) as? SqlFile)?.virtualFile ?: return
    DbRunner.chooseSession(project, file, e.getData(PlatformCoreDataKeys.CONTEXT_COMPONENT))
  }
}

class SqlSelectSchemaAction : DumbAwareAction() {
  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    val file = (e.getData(CommonDataKeys.PSI_FILE) as? SqlFile)?.virtualFile
    val project = e.project
    e.presentation.isEnabledAndVisible = file != null && project != null && DbConsoles.dataSourceFor(project, file) != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val file = (e.getData(CommonDataKeys.PSI_FILE) as? SqlFile)?.virtualFile ?: return
    DbRunner.chooseSchema(project, file, e.getData(PlatformCoreDataKeys.CONTEXT_COMPONENT))
  }
}

/**
 * In a `.sql` editor, Run Statement, Query History and Cancel (on Stop's keys) win over editor actions bound to the same keys (Cmd/Ctrl+Enter is
 * also Split Line and Generate); other editors keep their order.
 *
 * Promoters get only the UI data of the context (the editor, not the PSI file), so the editor's file type tells a `.sql` editor.
 */
class SqlActionPromoter : ActionPromoter {
  override fun promote(actions: List<AnAction>, context: DataContext): List<AnAction> {
    if (!isSqlEditor(context)) return emptyList()
    return actions.filterIsInstance<SqlRunStatementAction>() + actions.filterIsInstance<DbShowHistoryAction>() + actions.filterIsInstance<DbCancelAction>()
  }

  companion object {
    fun isSqlEditor(context: DataContext): Boolean {
      val file = context.getData(CommonDataKeys.EDITOR)?.virtualFile ?: context.getData(PlatformCoreDataKeys.FILE_EDITOR)?.file ?: return false
      return com.intellij.openapi.fileTypes.FileTypeRegistry.getInstance().isFileOfType(file, SqlFileType.INSTANCE)
    }
  }
}

/**
 * One line above a `.sql` file once the project has data sources: which one Ctrl+Enter runs on (with a link to change
 * it; consoles are tied to theirs), the schema it runs in (a link to choose another), and the commit mode: Auto-commit, or Manual with the open transaction's statement
 * count and Commit / Roll Back links.
 */
class SqlDataSourceNotificationProvider : EditorNotificationProvider {
  override fun collectNotificationData(project: Project, file: VirtualFile): Function<in FileEditor, out JComponent?>? {
    if (file.fileType != SqlFileType.INSTANCE) return null
    val service = DbDataSourceService.getInstance(project)
    if (service.dataSources.isEmpty()) return null
    // a console whose data source was removed can be attached to another one, like any .sql file
    val console = DbConsoles.isConsole(file) && !DbConsoles.isOrphan(project, file)
    val selected = DbConsoles.dataSourceFor(project, file)
    return Function { editor ->
      EditorNotificationPanel(editor, EditorNotificationPanel.Status.Info).apply {
        val source = PhantomDbBundle.message("db.datasource.current", selected?.name ?: PhantomDbBundle.message("db.datasource.none"))
        val pending = selected?.let { DbPendingChanges.getInstanceIfCreated(project)?.of(it.id)?.size } ?: 0
        val mode = when {
          selected == null -> null
          selected.readOnly -> PhantomDbBundle.message("db.tree.read.only")
          selected.manualCommit -> PhantomDbBundle.message("db.tx.manual", pending)
          else -> PhantomDbBundle.message("db.tx.auto")
        }
        text = listOfNotNull(if (console) null else source, mode).joinToString("  ·  ")
        selected?.let { icon(PhantomDbIcons.forDataSource(it)) }
        if (!console) {
          createActionLabel(PhantomDbBundle.message("db.datasource.change")) {
            DbRunner.chooseDataSource(project, file, this) {}
          }
        }
        if (selected != null) {
          val schema = DbRunner.schemaText(DbConsoles.schemaFor(project, file) ?: DbSchemaChoice.DEFAULT)
          createActionLabel(PhantomDbBundle.message("db.schema.current", schema)) { DbRunner.chooseSchema(project, file, this) }
        }
        if (selected != null && !selected.singleSession && !selected.manualCommit) {
          val session = DbConsoles.sessionFor(project, file)
          val name = if (session == file.url) PhantomDbBundle.message("db.session.own") else DbConsoles.sessionName(session)
          createActionLabel(PhantomDbBundle.message("db.session.current", name)) { DbRunner.chooseSession(project, file, this) }
        }
        if (selected != null && !selected.readOnly) {
          if (selected.manualCommit && pending > 0) {
            createActionLabel(PhantomDbBundle.message("db.changes.commit")) { DbEndTransactionAction.end(project, selected, commit = true) }
            createActionLabel(PhantomDbBundle.message("db.changes.rollback")) { DbEndTransactionAction.end(project, selected, commit = false) }
          }
          createActionLabel(PhantomDbBundle.message(if (selected.manualCommit) "db.tx.to.auto" else "db.tx.to.manual")) {
            DbTransactions.setManual(project, selected, !selected.manualCommit)
          }
        }
      }
    }
  }
}
