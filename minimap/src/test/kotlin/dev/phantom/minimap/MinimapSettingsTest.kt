// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.actionSystem.ToggleAction
import com.intellij.openapi.editor.colors.CodeInsightColors
import com.intellij.openapi.editor.colors.EditorColors
import com.intellij.testFramework.TestActionEvent
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.ui.components.ActionLink
import com.intellij.util.ui.UIUtil
import com.intellij.util.xmlb.XmlSerializer
import java.awt.Color
import java.awt.Component
import java.awt.Container
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JComponent

class MinimapSettingsTest : BasePlatformTestCase() {
  override fun tearDown() {
    try {
      MinimapSettings.getInstance().loadState(MinimapState())
    } finally {
      super.tearDown()
    }
  }

  fun `test every setting survives saving and loading`() {
    val state = MinimapState().apply {
      pixelsPerLine = 3
      pixelsPerColumn = 2
      renderStyle = RenderStyle.BLOCKS
      viewportColor = "#ff8800"
      viewportOpacity = 40
      viewportOnHover = true
      markErrors = false
      markWarnings = false
      markSearchResults = false
      markVcsChanges = false
      markBookmarks = false
      clickAction = ClickAction.PROPORTIONAL
      dragToScroll = false
      minEditorWidth = 500
      disabledExtensions = "md, log"
      hiddenFileTypes = mutableListOf("JSON")
    }
    val loaded = XmlSerializer.deserialize(XmlSerializer.serialize(state), MinimapState::class.java)
    assertEquals(state, loaded)
    assertEquals(RenderStyle.BLOCKS, loaded.renderStyle)
    assertEquals(listOf("JSON"), loaded.hiddenFileTypes)
  }

  fun `test toggling a file type is remembered once`() {
    val settings = MinimapSettings.getInstance()
    settings.setHidden("JSON", true)
    settings.setHidden("JSON", true)
    assertEquals(listOf("JSON"), settings.state.hiddenFileTypes)
    settings.setHidden("JSON", false)
    assertEmpty(settings.state.hiddenFileTypes)
  }

  fun `test file rules`() {
    val state = MinimapState().apply {
      disabledExtensions = ".MD; log  txt"
      hiddenFileTypes = mutableListOf("JSON")
    }
    assertEquals(listOf("md", "log", "txt"), MinimapRules.parseList(state.disabledExtensions))
    assertFalse(MinimapRules.allowedFor(state, "md", "Markdown"))
    assertFalse(MinimapRules.allowedFor(state, "json", "JSON"))
    assertTrue(MinimapRules.allowedFor(state, "kt", "Kotlin"))
    assertTrue(MinimapRules.allowedFor(state, null, null))
    assertTrue(MinimapRules.fitsEditor(300, 0))
    assertFalse(MinimapRules.fitsEditor(300, 400))
    assertTrue(MinimapRules.fitsEditor(400, 400))
  }

  fun `test viewport color uses the chosen color and opacity`() {
    val state = MinimapState()
    assertEquals(Color(10, 20, 30, 48), MinimapRules.viewportColor(state, Color(10, 20, 30)))
    state.viewportColor = "#ff8800"
    state.viewportOpacity = 100
    assertEquals(Color(255, 136, 0, 255), MinimapRules.viewportColor(state, Color.BLACK))
  }

  fun `test marks follow their toggles`() {
    assertEquals(MarkerKind.ERROR, MinimapMarkers.kindOf(HighlightSeverity.ERROR, null))
    assertEquals(MarkerKind.WARNING, MinimapMarkers.kindOf(HighlightSeverity.WARNING, null))
    assertEquals(MarkerKind.SEARCH, MinimapMarkers.kindOf(null, EditorColors.SEARCH_RESULT_ATTRIBUTES))
    assertEquals(MarkerKind.BOOKMARK, MinimapMarkers.kindOf(null, CodeInsightColors.BOOKMARKS_ATTRIBUTES))
    assertEquals(MarkerKind.OTHER, MinimapMarkers.kindOf(HighlightSeverity.INFORMATION, null))
    val state = MinimapState().apply { markWarnings = false }
    assertTrue(MinimapMarkers.shown(MarkerKind.ERROR, state))
    assertFalse(MinimapMarkers.shown(MarkerKind.WARNING, state))
    assertTrue(MinimapMarkers.shown(MarkerKind.OTHER, state))
  }

  fun `test disabled extension and hidden file type get no panel`() {
    myFixture.configureByText("a.txt", "hello\n")
    val editor = myFixture.editor
    MinimapSettings.getInstance().state.disabledExtensions = "txt"
    MinimapEditorListener.install(editor, editor.editorKind)
    assertNull(MinimapEditorListener.panelOf(editor))
    MinimapSettings.getInstance().state.disabledExtensions = ""
    MinimapSettings.getInstance().setHidden(myFixture.file.virtualFile.fileType.name, true)
    MinimapEditorListener.install(editor, editor.editorKind)
    assertNull(MinimapEditorListener.panelOf(editor))
  }

  fun `test toggle action hides the minimap for the file type`() {
    myFixture.configureByText("a.txt", "hello\n")
    val action = ActionManager.getInstance().getAction("dev.phantom.minimap.Toggle") as ToggleAction
    val event = TestActionEvent.createTestEvent(action, SimpleDataContext.getSimpleContext(CommonDataKeys.EDITOR, myFixture.editor))
    assertTrue(action.isSelected(event))
    action.setSelected(event, false)
    assertEquals(listOf(myFixture.file.virtualFile.fileType.name), MinimapSettings.getInstance().state.hiddenFileTypes)
    assertFalse(action.isSelected(event))
  }
  fun `test settings page applies and renders`() {
    val configurable = MinimapConfigurable()
    try {
      val component = configurable.createComponent() as JComponent
      configurable.reset()
      assertFalse(configurable.isModified)
      component.setSize(component.preferredSize.width.coerceAtLeast(600), component.preferredSize.height)
      layoutTree(component)
      val image = BufferedImage(component.width, component.height, BufferedImage.TYPE_INT_RGB)
      val g = image.createGraphics()
      g.color = component.background ?: Color.WHITE
      g.fillRect(0, 0, image.width, image.height)
      component.printAll(g)
      g.dispose()
      System.getenv("MINIMAP_SETTINGS_PNG")?.let { ImageIO.write(image, "png", File(it)) }
      assertTrue(component.height > 0)
    } finally {
      configurable.disposeUIResources()
    }
  }

  fun `test reset link clears the chosen box color`() {
    MinimapSettings.getInstance().state.viewportColor = "#ff8800"
    val configurable = MinimapConfigurable()
    try {
      val component = configurable.createComponent() as JComponent
      configurable.reset()
      val link = UIUtil.findComponentsOfType(component, ActionLink::class.java)
        .single { it.text == MinimapBundle.message("settings.viewportColor.reset") }
      link.doClick()
      assertTrue(configurable.isModified)
      configurable.apply()
      assertEquals("", MinimapSettings.getInstance().state.viewportColor.orEmpty())
    } finally {
      configurable.disposeUIResources()
    }
  }

  private fun layoutTree(c: Component) {
    c.doLayout()
    if (c is Container) c.components.forEach(::layoutTree)
  }
}
