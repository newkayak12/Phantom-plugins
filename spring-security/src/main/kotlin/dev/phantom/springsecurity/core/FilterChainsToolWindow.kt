// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.springsecurity.core

import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.readAction
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.pom.Navigatable
import com.intellij.psi.PsiMethod
import com.intellij.psi.SmartPointerManager
import com.intellij.psi.SmartPsiElementPointer
import com.intellij.ui.ColoredListCellRenderer
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.content.ContentFactory
import com.intellij.util.concurrency.AppExecutorUtil
import java.awt.BorderLayout
import java.awt.event.MouseEvent
import javax.swing.DefaultListModel
import javax.swing.JList
import javax.swing.JPanel

/** One filter chain as the tool window lists it. */
class FilterChainRow(val text: String, val tooltip: String, val method: SmartPsiElementPointer<PsiMethod>)

object FilterChainRows {
  fun of(project: Project): List<FilterChainRow> {
    val chains = FilterChains.all(project)
    val pointers = SmartPointerManager.getInstance(project)
    return chains.mapIndexed { index, chain ->
      val owner = chain.method.containingClass?.name.orEmpty()
      val order = chain.order?.toString() ?: PhantomSpringSecurityBundle.message("marker.order.default")
      val matcher = if (chain.matchesEveryRequest) PhantomSpringSecurityBundle.message("marker.matcher.any")
      else PhantomSpringSecurityBundle.message("marker.matcher", chain.securityMatchers.joinToString(", "))
      val text = PhantomSpringSecurityBundle.message("toolwindow.row", index + 1, owner, chain.method.name, order, matcher)
      FilterChainRow(text, FilterChainLineMarkerProvider.tooltip(chain.method), pointers.createSmartPsiElementPointer(chain.method))
    }
  }
}

/** Shown only in projects with a module that has Spring Security's web module. */
class FilterChainsToolWindowFactory : ToolWindowFactory, DumbAware {
  override suspend fun isApplicableAsync(project: Project): Boolean =
    readAction { ModuleManager.getInstance(project).modules.any { SecurityGate.isSecurityModule(it) } }

  override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
    val panel = FilterChainsPanel(project, toolWindow.disposable)
    toolWindow.contentManager.addContent(ContentFactory.getInstance().createContent(panel, null, false))
  }
}

/** The project's filter chains in the order Spring Security tries them; double-click opens the bean method. */
class FilterChainsPanel(private val project: Project, parent: Disposable) : JPanel(BorderLayout()), Disposable {
  private val model = DefaultListModel<FilterChainRow>()
  private val list = object : JBList<FilterChainRow>(model) {
    override fun getToolTipText(event: MouseEvent): String? = locationToIndex(event.point).takeIf { it >= 0 }?.let { model.getElementAt(it).tooltip }
  }

  init {
    Disposer.register(parent, this)
    list.emptyText.text = PhantomSpringSecurityBundle.message("toolwindow.empty")
    list.cellRenderer = object : ColoredListCellRenderer<FilterChainRow>() {
      override fun customizeCellRenderer(list: JList<out FilterChainRow>, value: FilterChainRow, index: Int, selected: Boolean, hasFocus: Boolean) {
        icon = AllIcons.Diff.Lock
        append(value.text)
      }
    }
    object : DoubleClickListener() {
      override fun onDoubleClick(event: MouseEvent): Boolean {
        (list.selectedValue?.method?.element as? Navigatable)?.navigate(true) ?: return false
        return true
      }
    }.installOn(list)
    val refresh = object : DumbAwareAction(PhantomSpringSecurityBundle.message("toolwindow.refresh"), null, AllIcons.Actions.Refresh) {
      override fun getActionUpdateThread() = ActionUpdateThread.EDT
      override fun actionPerformed(e: AnActionEvent) = refresh()
    }
    val toolbar = ActionManager.getInstance().createActionToolbar("PhantomSpringSecurityFilterChains", DefaultActionGroup(refresh), true)
    toolbar.targetComponent = this
    add(toolbar.component, BorderLayout.NORTH)
    add(JBScrollPane(list), BorderLayout.CENTER)
    refresh()
  }

  private fun refresh() {
    ReadAction.nonBlocking<List<FilterChainRow>> { FilterChainRows.of(project) }
      .inSmartMode(project)
      .expireWith(this)
      .finishOnUiThread(ModalityState.any()) { rows -> model.clear(); rows.forEach(model::addElement) }
      .submit(AppExecutorUtil.getAppExecutorService())
  }

  override fun dispose() = Unit
}
