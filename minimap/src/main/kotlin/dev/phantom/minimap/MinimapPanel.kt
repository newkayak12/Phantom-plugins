// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.ide.bookmark.BookmarksManager
import com.intellij.ide.bookmark.LineBookmark
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.LogicalPosition
import com.intellij.openapi.editor.VisualPosition
import com.intellij.openapi.editor.colors.CodeInsightColors
import com.intellij.openapi.editor.colors.EditorColors
import com.intellij.openapi.editor.colors.TextAttributesKey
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
import com.intellij.openapi.vcs.ex.LineStatusTracker
import com.intellij.openapi.vcs.ex.LineStatusTrackerI
import com.intellij.openapi.vcs.ex.LineStatusTrackerListener
import com.intellij.openapi.vcs.ex.Range
import com.intellij.openapi.vcs.impl.LineStatusTrackerManager
import com.intellij.util.Alarm
import com.intellij.util.concurrency.AppExecutorUtil
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.HierarchyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import javax.swing.JComponent
/**
 * The minimap beside one editor. The picture is drawn in a background read action, and only for the rows a document
 * change touched while the row count stays the same; nothing is drawn while the panel is not showing.
 */
class MinimapPanel(private val editor: EditorEx, private val settings: MinimapState) : JComponent(), Disposable {
  private val imageWidth = settings.width.coerceIn(MIN_WIDTH, MAX_WIDTH)
  private val alarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
  private val vcsAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
  private var image: BufferedImage? = null
  private var starts = IntArray(0)
  private var markers = IntArray(0)
  private var markerColors = emptyArray<Color>()
  private var full = true
  private var dirtyStart = Int.MAX_VALUE
  private var dirtyEnd = -1
  private var dragOffset: Int? = null
  private var hovered = false
  private var vcsRanges = IntArray(0)
  private var vcsColors = emptyArray<Color>()

  @Volatile
  private var tracker: LineStatusTrackerI<*>? = null

  // A commit, rollback or base revision load changes the tracker's ranges without any document or markup event.
  private val trackerListener = object : LineStatusTrackerListener {
    override fun onBecomingValid() = scheduleVcs()
    override fun onRangesChanged() = scheduleVcs()
  }
  private val resizeListener = object : ComponentAdapter() {
    override fun componentResized(e: ComponentEvent) {
      updateVisibility()
    }
  }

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
    editor.project?.let { project ->
      watchTracker(LineStatusTrackerManager.getInstance(project).getLineStatusTracker(editor.document))
      project.messageBus.connect(this).subscribe(LineStatusTrackerManager.TOPIC, object : LineStatusTrackerManager.Listener {
        override fun onTrackerAdded(tracker: LineStatusTracker<*>) {
          if (tracker.document == editor.document) watchTracker(tracker)
        }

        override fun onTrackerRemoved(tracker: LineStatusTracker<*>) {
          if (tracker === this@MinimapPanel.tracker) watchTracker(null)
        }
      })
    }

    val mouse = object : MouseAdapter() {
      override fun mousePressed(e: MouseEvent) {
        dragOffset = currentImageOffset()
        scrollTo(e.y)
      }

      override fun mouseDragged(e: MouseEvent) {
        if (settings.dragToScroll) scrollTo(e.y)
      }

      override fun mouseReleased(e: MouseEvent) {
        dragOffset = null
      }

      override fun mouseEntered(e: MouseEvent) {
        hovered = true
        repaint()
      }

      override fun mouseExited(e: MouseEvent) {
        hovered = false
        repaint()
      }
    }
    addMouseListener(mouse)
    addMouseMotionListener(mouse)
    editor.component.addComponentListener(resizeListener)
    // A hidden minimap (a background tab, a closed split) gives its picture back instead of keeping one per open editor,
    // and draws it again when it shows.
    addHierarchyListener { e ->
      if (e.changeFlags and HierarchyEvent.SHOWING_CHANGED.toLong() != 0L) {
        if (isShowing) invalidateAll() else releaseImage()
      }
    }
  }

  private fun releaseImage() {
    alarm.cancelAllRequests()
    image = null
    full = true
  }

  /** Hides the minimap for long files and narrow editors; the editor's BorderLayout then gives its width back. */
  private fun updateVisibility(): Boolean {
    val show = editor.document.lineCount <= settings.maxLines &&
      MinimapRules.fitsEditor(editor.component.width, settings.minEditorWidth)
    if (show != isVisible) {
      isVisible = show
      editor.component.revalidate()
      if (show) schedule()
    }
    return show
  }

  /** Follows [newTracker]'s range changes instead of the previous tracker's. */
  internal fun watchTracker(newTracker: LineStatusTrackerI<*>?) {
    tracker?.removeListener(trackerListener)
    tracker = newTracker
    newTracker?.addListener(trackerListener)
    scheduleVcs()
  }

  /** Debounces VCS mark updates; they are cheap, so they run without redrawing the picture. */
  private fun scheduleVcs() {
    vcsAlarm.cancelAllRequests()
    vcsAlarm.addRequest({
      if (!editor.isDisposed) {
        collectVcsChanges()
        repaint()
      }
    }, DEBOUNCE_MS)
  }

  internal val vcsMarkCount: Int get() = vcsColors.size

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
    if (!updateVisibility()) return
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
    val scale = scaleFor(rows)
    draw(newStarts, from, to, if (sameShape) current!! else MinimapRenderer.newImage(imageWidth, rows, scale.pixelsPerRow, scale.rowsPerPixel))
  }

  /** Renders rows [from, to) into [target] in a background read action, dropped if the document changed meanwhile. */
  private fun draw(newStarts: IntArray, from: Int, to: Int, target: BufferedImage) {
    val document = editor.document
    val stamp = document.modificationStamp
    val defaultColor = editor.colorsScheme.defaultForeground.rgb
    val scale = scaleFor(newStarts.size)
    ReadAction.nonBlocking<BufferedImage?> {
      if (document.modificationStamp != stamp) return@nonBlocking null
      val iterator = editor.highlighter.createIterator(newStarts.getOrElse(from) { 0 })
      MinimapRenderer.render(target, document.immutableCharSequence, newStarts, from, to, scale) { offset ->
        while (!iterator.atEnd() && iterator.end <= offset) iterator.advance()
        if (iterator.atEnd()) defaultColor else iterator.textAttributes.foregroundColor?.rgb ?: defaultColor
      }
      target
    }.expireWith(this).coalesceBy(this).finishOnUiThread(ModalityState.any()) { result ->
      if (result == null) {
        invalidateAll()
      } else if (isShowing) {
        starts = newStarts
        image = result
        repaint()
      }
    }.submit(AppExecutorUtil.getAppExecutorService())
  }

  /**
   * Marks the editor's scrollbar shows become ticks at the outer edge, filtered by the marker settings; VCS changes are
   * read from the file's LineStatusTracker and drawn as a bar at the inner edge, bookmarks from BookmarksManager.
   */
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
        val kind = MinimapMarkers.kindOf(HighlightInfo.fromRangeHighlighter(highlighter)?.severity, highlighter.textAttributesKey)
        // Bookmarks are drawn from BookmarksManager below, so their own scrollbar marks would only duplicate them.
        if (!MinimapMarkers.shown(kind, settings) || kind == MarkerKind.BOOKMARK) continue
        rows += editor.offsetToVisualLine(highlighter.startOffset.coerceAtMost(length), false)
        colors += color
      }
    }
    collectBookmarks(rows, colors)
    markers = rows.toIntArray()
    markerColors = colors.toTypedArray()
    collectVcsChanges()
  }
  private fun collectBookmarks(rows: MutableList<Int>, colors: MutableList<Color>) {
    val project = editor.project ?: return
    val file = editor.virtualFile ?: return
    if (!settings.markBookmarks) return
    val scheme = editor.colorsScheme
    val color = scheme.getAttributes(CodeInsightColors.BOOKMARKS_ATTRIBUTES)?.errorStripeColor ?: scheme.defaultForeground
    for (bookmark in BookmarksManager.getInstance(project)?.bookmarks.orEmpty()) {
      if (bookmark is LineBookmark && bookmark.file == file) {
        rows += visualRowOfLine(bookmark.line)
        colors += color
      }
    }
  }

  private fun collectVcsChanges() {
    val rows = ArrayList<Int>()
    val colors = ArrayList<Color>()
    val tracker = if (settings.markVcsChanges) tracker else null
    for (range in tracker?.getRanges().orEmpty()) {
      val key = when (range.type) {
        Range.INSERTED -> EditorColors.ADDED_LINES_COLOR
        Range.DELETED -> EditorColors.DELETED_LINES_COLOR
        else -> EditorColors.MODIFIED_LINES_COLOR
      }
      val color = editor.colorsScheme.getColor(key) ?: continue
      rows += visualRowOfLine(range.line1)
      rows += visualRowOfLine(maxOf(range.line1, range.line2 - 1))
      colors += color
    }
    vcsRanges = rows.toIntArray()
    vcsColors = colors.toTypedArray()
  }

  private fun visualRowOfLine(line: Int): Int {
    val last = (editor.document.lineCount - 1).coerceAtLeast(0)
    return editor.logicalToVisualPosition(LogicalPosition(line.coerceIn(0, last), 0)).line
  }

  private fun scaleFor(rows: Int) = MinimapScale(
    MinimapRenderer.pixelsPerRow(rows, settings.pixelsPerLine),
    settings.pixelsPerColumn.coerceIn(1, MAX_SCALE),
    settings.renderStyle,
    MinimapRenderer.rowsPerPixel(rows),
  )

  private fun currentImageOffset(): Int {
    val visible = editor.scrollingModel.visibleArea
    val fraction = MinimapGeometry.scrollFraction(visible.y, editor.contentComponent.height, visible.height)
    return MinimapGeometry.imageOffset(image?.height ?: 0, height, fraction)
  }

  private fun scrollTo(y: Int) {
    val scrolling = editor.scrollingModel
    val visibleHeight = scrolling.visibleArea.height
    val target = if (settings.clickAction == ClickAction.PROPORTIONAL) {
      MinimapGeometry.proportionalScroll(y, height, editor.contentComponent.height, visibleHeight)
    } else {
      val scale = scaleFor(starts.size)
      val row = MinimapGeometry.rowAt(y, dragOffset ?: currentImageOffset(), scale.pixelsPerRow, scale.rowsPerPixel)
      (editor.visualLineToY(row) - visibleHeight / 2).coerceAtLeast(0)
    }
    scrolling.disableAnimation()
    scrolling.scrollVertically(target)
    scrolling.enableAnimation()
  }

  override fun paintComponent(g: Graphics) {
    val scheme = editor.colorsScheme
    g.color = scheme.defaultBackground
    g.fillRect(0, 0, width, height)
    val picture = image ?: return
    val offset = currentImageOffset()
    val scale = scaleFor(starts.size)
    val ppr = scale.pixelsPerRow
    g.drawImage(picture, 0, -offset, null)
    for (i in markers.indices) {
      g.color = markerColors[i]
      g.fillRect(width - MARKER_WIDTH, scale.rowY(markers[i]) - offset, MARKER_WIDTH, maxOf(ppr, 2))
    }
    for (i in vcsColors.indices) {
      g.color = vcsColors[i]
      val top = scale.rowY(vcsRanges[2 * i]) - offset
      g.fillRect(0, top, VCS_WIDTH, maxOf(scale.rowY(vcsRanges[2 * i + 1] + 1) - offset - top, 2))
    }
    if (settings.viewportOnHover && !hovered) return
    val visible = editor.scrollingModel.visibleArea
    val lineHeight = editor.lineHeight.coerceAtLeast(1)
    g.color = MinimapRules.viewportColor(settings, scheme.defaultForeground)
    g.fillRect(0, scale.rowY(visible.y / lineHeight) - offset, width, scale.height((visible.height / lineHeight).coerceAtLeast(1)))
  }

  override fun dispose() {
    tracker?.removeListener(trackerListener)
    tracker = null
    editor.component.removeComponentListener(resizeListener)
    image = null
  }

  private companion object {
    const val DEBOUNCE_MS = 200
    const val MARKER_WIDTH = 3
    const val VCS_WIDTH = 2
  }
}

enum class MarkerKind { ERROR, WARNING, SEARCH, BOOKMARK, OTHER }

/** Which marker setting a scrollbar mark falls under. */
object MinimapMarkers {
  private val SEARCH_KEYS = setOf(
    EditorColors.SEARCH_RESULT_ATTRIBUTES,
    EditorColors.WRITE_SEARCH_RESULT_ATTRIBUTES,
    EditorColors.TEXT_SEARCH_RESULT_ATTRIBUTES,
  )

  fun kindOf(severity: HighlightSeverity?, key: TextAttributesKey?): MarkerKind = when {
    severity != null && severity >= HighlightSeverity.ERROR -> MarkerKind.ERROR
    severity != null && severity >= HighlightSeverity.WEAK_WARNING -> MarkerKind.WARNING
    key in SEARCH_KEYS -> MarkerKind.SEARCH
    key == CodeInsightColors.BOOKMARKS_ATTRIBUTES -> MarkerKind.BOOKMARK
    else -> MarkerKind.OTHER
  }

  fun shown(kind: MarkerKind, settings: MinimapState): Boolean = when (kind) {
    MarkerKind.ERROR -> settings.markErrors
    MarkerKind.WARNING -> settings.markWarnings
    MarkerKind.SEARCH -> settings.markSearchResults
    MarkerKind.BOOKMARK -> settings.markBookmarks
    MarkerKind.OTHER -> true
  }
}
