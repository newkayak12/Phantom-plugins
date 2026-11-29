// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.graphql.run

import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.testFramework.LightVirtualFile
import com.intellij.util.io.HttpRequests
import dev.phantom.graphql.GraphQLBundle
import dev.phantom.graphql.lang.GraphQLFileType
import java.io.IOException

private const val ENDPOINT_KEY = "dev.phantom.graphql.endpoint"

/**
 * Sends the selected text, or the whole GraphQL file, as a query to an endpoint the user types in each time.
 * This is the plugin's only network request, and it happens only when the user runs this action.
 */
internal class RunGraphQLQueryAction : AnAction() {
  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabledAndVisible =
      e.project != null && e.getData(CommonDataKeys.EDITOR) != null && e.getData(CommonDataKeys.VIRTUAL_FILE)?.fileType == GraphQLFileType
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val editor = e.getData(CommonDataKeys.EDITOR) ?: return
    val query = editor.selectionModel.selectedText?.takeIf { it.isNotBlank() } ?: editor.document.text
    val properties = PropertiesComponent.getInstance(project)
    val endpoint = Messages.showInputDialog(
      project,
      GraphQLBundle.message("run.endpoint.prompt"),
      GraphQLBundle.message("run.title"),
      null,
      properties.getValue(ENDPOINT_KEY, ""),
      null,
    )?.trim() ?: return
    if (!isHttpUrl(endpoint)) {
      Messages.showErrorDialog(project, GraphQLBundle.message("run.endpoint.invalid", endpoint), GraphQLBundle.message("run.title"))
      return
    }
    properties.setValue(ENDPOINT_KEY, endpoint)
    object : Task.Backgroundable(project, GraphQLBundle.message("run.progress", endpoint), true) {
      override fun run(indicator: ProgressIndicator) {
        val response = try {
          HttpRequests.post(endpoint, "application/json")
            .accept("application/json")
            .throwStatusCodeException(false)
            .connect { request ->
              request.write(requestBody(query))
              request.readString(indicator)
            }
        } catch (ex: IOException) {
          GraphQLBundle.message("run.failed", ex.message ?: ex.javaClass.simpleName)
        }
        ApplicationManager.getApplication().invokeLater({ showResponse(project, response) }, project.disposed)
      }
    }.queue()
  }

  private fun showResponse(project: Project, response: String) {
    FileEditorManager.getInstance(project).openFile(LightVirtualFile("graphql-response.json", response), true)
  }
}

internal fun isHttpUrl(text: String): Boolean = text.startsWith("http://") || text.startsWith("https://")

/** The JSON body of a GraphQL-over-HTTP POST request. */
internal fun requestBody(query: String): String = "{\"query\":" + jsonString(query) + "}"

private fun jsonString(text: String): String = buildString {
  append('"')
  for (c in text) {
    when {
      c == '"' -> append("\\\"")
      c == '\\' -> append("\\\\")
      c == '\n' -> append("\\n")
      c == '\r' -> append("\\r")
      c == '\t' -> append("\\t")
      c < ' ' -> append("\\u%04x".format(c.code))
      else -> append(c)
    }
  }
  append('"')
}
