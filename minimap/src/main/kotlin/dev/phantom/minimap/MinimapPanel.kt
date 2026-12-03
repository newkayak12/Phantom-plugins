// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.editor.VisualPosition
import com.intellij.openapi.editor.colors.EditorColorsListener
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.editor.ex.FoldingListener
import com.intellij.openapi.editor.ex.MarkupModelEx
import com.intellij.openapi.editor.ex.RangeHighlighterEx
import com.intellij.openapi.editor.impl.DocumentMarkupModel
import com.intellij.openapi.editor.impl.event.MarkupModelListener
import com.intellij.util.Alarm
import com.intellij.util.concurrency.AppExecutorUtil
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import javax.swing.JComponent

/**
 * The minimap beside one editor. The picture is drawn in a background read action, and only for the rows a document
 * change touched while the row count stays the same; nothing is drawn while the panel is not showing.
 */
class MinimapPanel(private val editor: EditorEx, private val imageWidth: Int) : JComponent(), Disposable {
  private val alarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
  private var image: BufferedImage? = null
  private var starts = IntArray(0)
  private var markers = IntArray(0)
  private var markerColors = emptyArray<Color>()
  private var full = true
  private var dirtyStart = Int.MAX_VALUE
  private var dirtyEnd = -1
  private var dragOffset: Int? = null

  init {
    preferredSize = Dimension(imageWidth, 0)
    cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
    editor.document.addDocumentListener(object : DocumentListener {
      private var linesBefore = 0

      override fun beforeDocumentChange(event: DocumentEvent) {
        linesBefore = event.document.lineCount
      }

      override fun documentChanged(event: DocumentEvent) {
        if (event.document.lineCount != linesBefore) {
          full = true
        } else {
          dirtyStart = minOf(dirtyStart, event.offset)
          dirtyEnd = maxOf(dirtyEnd, event.offset + event.newLength)
        }
        schedule()
      }
    }, this)
    editor.foldingModel.addListener(object : FoldingListener {
      override fun onFoldProcessingEnd() = invalidateAll()
    }, this)
    editor.scrollingModel.addVisibleAreaListener({ repaint() }, this)
    val markerListener = object : MarkupModelListener {
      override fun afterAdded(highlighter: RangeHighlighterEx) = schedule()
      override fun afterRemoved(highlighter: RangeHighlighterEx) = schedule()
    }
    (editor.markupModel as? MarkupModelEx)?.addMarkupModelListener(this, markerListener)
    (DocumentMarkupModel.forDocument(editor.document, editor.project, false) as? MarkupModelEx)
      ?.addMarkupModelListener(this, markerListener)
    ApplicationManager.getApplication().messageBus.connect(this)
      .subscribe(EditorColorsManager.TOPIC, EditorColorsListener { invalidateAll() })

    val mouse = object : MouseAdapter() {
      override fun mousePressed(e: MouseEvent) {
        dragOffset = currentImageOffset()
        scrollTo(e.y)
      }

      override fun mouseDragged(e: MouseEvent) = scrollTo(e.y)

      override fun mouseReleased(e: MouseEvent) {
        dragOffset = null
      }
    }
    addMouseListener(mouse)
    addMouseMotionListener(mouse)
  }

  private fun invalidateAll() {
    full = true
    schedule()
  }

  override fun addNotify() {
    super.addNotify()
    schedule()
  }

  /** Debounces redraws; an editor that is not showing (a background tab) does no work until it shows again. */
  private fun schedule() {
    if (!isShowing) return
    alarm.cancelAllRequests()
    alarm.addRequest(::rebuild, DEBOUNCE_MS)
  }

  private fun rebuild() {
    if (editor.isDisposed || !isShowing) return
    val document = editor.document
    isVisible = document.lineCount <= MinimapSettings.getInstance().state.maxLines
    if (!isVisible) return
    // Visual row starts are read on the EDT because the folding and soft wrap models are only read there.
    val rows = editor.offsetToVisualLine(document.textLength, false) + 1
    val newStarts = IntArray(rows) { editor.visualPositionToOffset(VisualPosition(it, 0)) }
    val current = image
    val sameShape = !full && current != null && newStarts.size == starts.size
    val from = if (sameShape) MinimapGeometry.rowOf(newStarts, dirtyStart) else 0
    val to = if (sameShape) MinimapGeometry.rowOf(newStarts, maxOf(dirtyStart, dirtyEnd)) + 1 else rows
    full = false
    dirtyStart = Int.MAX_VALUE
    dirtyEnd = -1
    collectMarkers()
    if (sameShape && from >= to) {
      repaint()
      return
    }
    draw(newStarts, from, to, if (sameShape) current!! else MinimapRenderer.newImage(imageWidth, rows))
  }

  /** Renders rows [from, to) into [target] in a background read action, dropped if the document changed meanwhile. */
  private fun draw(newStarts: IntArray, from: Int, to: Int, target: BufferedImage) {
    val document = editor.document
    val stamp = document.modificationStamp
    val defaultColor = editor.colorsScheme.defaultForeground.rgb
    ReadAction.nonBlocking<BufferedImage?> {
      if (document.modificationStamp != stamp) return@nonBlocking null
      val iterator = editor.highlighter.createIterator(newStarts.getOrElse(from) { 0 })
      MinimapRenderer.render(target, document.immutableCharSequence, newStarts, from, to) { offset ->
        while (!iterator.atEnd() && iterator.end <= offset) iterator.advance()
        if (iterator.atEnd()) defaultColor else iterator.textAttributes.foregroundColor?.rgb ?: defaultColor
      }
      target
    }.expireWith(this).coalesceBy(this).finishOnUiThread(ModalityState.any()) { result ->
      if (result == null) {
        invalidateAll()
      } else {
        starts = newStarts
        image = result
        repaint()
      }
    }.submit(AppExecutorUtil.getAppExecutorService())
  }

  /** Marks the editor's scrollbar shows (errors, warnings, search results, changes) become ticks at the outer edge. */
  private fun collectMarkers() {
    val scheme = editor.colorsScheme
    val rows = ArrayList<Int>()
    val colors = ArrayList<Color>()
    val models = listOfNotNull(editor.markupModel, DocumentMarkupModel.forDocument(editor.document, editor.project, false))
    val length = editor.document.textLength
    for (model in models) {
      for (highlighter in model.allHighlighters) {
        if (!highlighter.isValid) continue
        val color = highlighter.getErrorStripeMarkColor(scheme) ?: continue
        rows += editor.offsetToVisualLine(highlighter.startOffset.coerceAtMost(length), false)
        colors += color
      }
    }
    markers = rows.toIntArray()
    markerColors = colors.toTypedArray()
  }

  private fun pixelsPerRow() = MinimapRenderer.pixelsPerRow(starts.size)

  private fun currentImageOffset(): Int {
    val visible = editor.scrollingModel.visibleArea
    val fraction = MinimapGeometry.scrollFraction(visible.y, editor.contentComponent.height, visible.height)
    return MinimapGeometry.imageOffset(image?.height ?: 0, height, fraction)
  }

  private fun scrollTo(y: Int) {
    val row = MinimapGeometry.rowAt(y, dragOffset ?: currentImageOffset(), pixelsPerRow())
    val scrolling = editor.scrollingModel
    val visibleHeight = scrolling.visibleArea.height
    scrolling.disableAnimation()
    scrolling.scrollVertically((editor.visualLineToY(row) - visibleHeight / 2).coerceAtLeast(0))
    scrolling.enableAnimation()
  }

  override fun paintComponent(g: Graphics) {
    val scheme = editor.colorsScheme
    g.color = scheme.defaultBackground
    g.fillRect(0, 0, width, height)
    val picture = image ?: return
    val offset = currentImageOffset()
    val ppr = pixelsPerRow()
    g.drawImage(picture, 0, -offset, null)
    for (i in markers.indices) {
      g.color = markerColors[i]
      g.fillRect(width - MARKER_WIDTH, markers[i] * ppr - offset, MARKER_WIDTH, maxOf(ppr, 2))
    }
    val visible = editor.scrollingModel.visibleArea
    val lineHeight = editor.lineHeight.coerceAtLeast(1)
    val foreground = scheme.defaultForeground
    g.color = Color(foreground.red, foreground.green, foreground.blue, VIEWPORT_ALPHA)
    g.fillRect(0, visible.y / lineHeight * ppr - offset, width, (visible.height / lineHeight).coerceAtLeast(1) * ppr)
  }

  override fun dispose() {
    image = null
  }

  private companion object {
    const val DEBOUNCE_MS = 200
    const val MARKER_WIDTH = 3
    const val VIEWPORT_ALPHA = 0x30
  }
}
