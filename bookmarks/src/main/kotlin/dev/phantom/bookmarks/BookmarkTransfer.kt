// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.bookmarks

import com.intellij.ide.bookmark.BookmarkGroup
import com.intellij.ide.bookmark.BookmarkProvider
import com.intellij.ide.bookmark.BookmarkType
import com.intellij.ide.bookmark.BookmarksManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.ui.SimpleListCellRenderer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.nio.file.Files

/** Stands for the project directory in exported URLs, so a group can be imported into another checkout. */
private const val PROJECT_DIR = "\$PROJECT_DIR\$"

private val prettyJson = Json { prettyPrint = true }

private fun projectUrl(project: Project): String? = project.basePath?.let(VfsUtilCore::pathToUrl)

/** A group as JSON: each bookmark keeps the provider that recreates it, its attributes and its note. */
internal fun exportGroup(project: Project, group: BookmarkGroup): String {
  val base = projectUrl(project)
  val json = buildJsonObject {
    put("group", group.name)
    putJsonArray("bookmarks") {
      group.getBookmarks().forEach { bookmark ->
        addJsonObject {
          put("provider", bookmark.provider.javaClass.name)
          group.getDescription(bookmark)?.takeIf { it.isNotEmpty() }?.let { put("description", it) }
          putJsonObject("attributes") {
            bookmark.attributes.forEach { (key, value) ->
              put(key, if (base != null && value.startsWith("$base/")) PROJECT_DIR + value.removePrefix(base) else value)
            }
          }
        }
      }
    }
  }
  return prettyJson.encodeToString(JsonElement.serializer(), json)
}

/** Adds the bookmarks of an exported group to the group of the same name; returns how many were added. */
internal fun importGroup(project: Project, text: String): Int {
  val manager = BookmarksManager.getInstance(project) ?: return 0
  val root = Json.parseToJsonElement(text).jsonObject
  val name = requireNotNull(root["group"]?.jsonPrimitive?.content) { "no group name" }
  val group = manager.getGroup(name) ?: manager.addGroup(name, false) ?: return 0
  val providers = BookmarkProvider.EP.getExtensions(project)
  val base = projectUrl(project)
  var added = 0
  root["bookmarks"]?.jsonArray?.forEach { element ->
    val item = element.jsonObject
    val providerName = item["provider"]?.jsonPrimitive?.content
    val provider = providers.firstOrNull { it.javaClass.name == providerName } ?: return@forEach
    val attributes = (item["attributes"] as? JsonObject).orEmpty().mapValues { (_, value) ->
      val content = (value as? JsonPrimitive)?.content.orEmpty()
      if (base != null && content.startsWith(PROJECT_DIR)) base + content.removePrefix(PROJECT_DIR) else content
    }
    val bookmark = provider.createBookmark(attributes) ?: return@forEach
    val description = item["description"]?.jsonPrimitive?.content
    if (group.canAdd(bookmark) && group.add(bookmark, BookmarkType.DEFAULT, description)) added++
  }
  return added
}

/** Saves one bookmark group, picked from a list when there are several, to a JSON file. */
class ExportBookmarkGroupAction : DumbAwareAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabled = e.project?.let { BookmarksManager.getInstance(it)?.groups?.isNotEmpty() } == true
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val groups = BookmarksManager.getInstance(project)?.groups.orEmpty()
    if (groups.size == 1) {
      save(project, groups.single())
      return
    }
    JBPopupFactory.getInstance().createPopupChooserBuilder(groups)
      .setTitle(BookmarksBundle.message("export.choose.group"))
      .setRenderer(SimpleListCellRenderer.create { label, group, _ -> label.text = group.name })
      .setItemChosenCallback { save(project, it) }
      .createPopup()
      .showCenteredInCurrentWindow(project)
  }

  private fun save(project: Project, group: BookmarkGroup) {
    val descriptor = FileSaverDescriptor(BookmarksBundle.message("export.title"), "", "json")
    val target = FileChooserFactory.getInstance().createSaveFileDialog(descriptor, project)
      .save(project.guessProjectDir(), "${group.name}.json") ?: return
    Files.writeString(target.file.toPath(), exportGroup(project, group))
  }
}

/** Reads a JSON file written by Export Bookmark Group into the group of the same name. */
class ImportBookmarkGroupAction : DumbAwareAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabled = e.project != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val descriptor = FileChooserDescriptorFactory.singleFile().withExtensionFilter("json")
    val file = FileChooser.chooseFile(descriptor, project, null) ?: return
    val title = BookmarksBundle.message("import.title")
    val added = try {
      importGroup(project, VfsUtilCore.loadText(file))
    } catch (e: IllegalArgumentException) {
      // Also kotlinx.serialization.SerializationException, which extends it
      Messages.showErrorDialog(project, BookmarksBundle.message("import.invalid", e.message.orEmpty()), title)
      return
    }
    Messages.showInfoMessage(project, BookmarksBundle.message("import.done", added), title)
  }
}
