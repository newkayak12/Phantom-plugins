// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.localinsights

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.fileEditor.FileEditor
import java.util.concurrent.ConcurrentHashMap

/**
 * IntelliJ keeps the editor's per-inspection latencies in package-private InspectionProfilerDataHolder, so on-the-fly
 * highlighting is measured per file instead: the wall time from DaemonListener.daemonStarting to daemonFinished, which
 * covers every highlighting pass, inspections included. A cancelled run (the user typed again) is not counted.
 */
class HighlightingTimingListener : DaemonCodeAnalyzer.DaemonListener {
  private val started = ConcurrentHashMap<String, Long>()

  override fun daemonStarting(fileEditors: Collection<FileEditor>) {
    val now = System.nanoTime()
    for (editor in fileEditors) editor.file?.let { started[it.path] = now }
  }

  override fun daemonFinished(fileEditors: Collection<FileEditor>) {
    val now = System.nanoTime()
    for (editor in fileEditors) {
      val file = editor.file ?: continue
      val start = started.remove(file.path) ?: continue
      InsightsStore.getInstance().recordHighlighting(file.path, (now - start) / NANOS_PER_MILLI)
    }
  }

  override fun daemonCancelEventOccurred(reason: String) {
    started.clear()
  }

  private companion object {
    const val NANOS_PER_MILLI = 1_000_000L
  }
}
