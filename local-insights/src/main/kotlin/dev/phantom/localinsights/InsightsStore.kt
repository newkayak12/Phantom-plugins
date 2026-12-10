// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.localinsights

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import java.util.concurrent.ConcurrentHashMap

/** Time spent by one inspection, summed over every file it ran on. */
data class InspectionTiming(val shortName: String, val displayName: String, val runs: Long, val totalMillis: Long, val maxMillis: Long)

/** Time a plugin's file-based indexes spent computing values, summed over indexing sessions. */
data class IndexingTiming(val plugin: String, val files: Long, val totalNanos: Long)

/** Wall time the editor spent highlighting one file, summed over finished daemon runs. */
data class HighlightingTiming(val path: String, val runs: Long, val totalMillis: Long, val maxMillis: Long)

/**
 * Timings kept in memory only, for the IDE session; nothing is persisted or sent, so the numbers are gone after a restart.
 * Highlighting keeps the [MAX_HIGHLIGHTED_FILES] files with the most time: one entry per file opened would otherwise grow
 * for as long as the IDE runs.
 */
@Service(Service.Level.APP)
class InsightsStore {
  private val inspections = ConcurrentHashMap<String, InspectionTiming>()
  private val indexing = ConcurrentHashMap<String, IndexingTiming>()
  private val highlighting = ConcurrentHashMap<String, HighlightingTiming>()

  fun recordInspection(shortName: String, displayName: String, millis: Long) {
    val duration = millis.coerceAtLeast(0)
    inspections.merge(shortName, InspectionTiming(shortName, displayName, 1, duration, duration)) { old, new ->
      old.copy(runs = old.runs + 1, totalMillis = old.totalMillis + new.totalMillis, maxMillis = maxOf(old.maxMillis, new.maxMillis))
    }
  }

  fun recordIndexing(plugin: String, files: Long, nanos: Long) {
    indexing.merge(plugin, IndexingTiming(plugin, files, nanos.coerceAtLeast(0))) { old, new ->
      old.copy(files = old.files + new.files, totalNanos = old.totalNanos + new.totalNanos)
    }
  }

  fun recordHighlighting(path: String, millis: Long) {
    val duration = millis.coerceAtLeast(0)
    highlighting.merge(path, HighlightingTiming(path, 1, duration, duration)) { old, new ->
      old.copy(runs = old.runs + 1, totalMillis = old.totalMillis + new.totalMillis, maxMillis = maxOf(old.maxMillis, new.maxMillis))
    }
    if (highlighting.size > MAX_HIGHLIGHTED_FILES) {
      highlighting.values.minByOrNull { it.totalMillis }?.let { highlighting.remove(it.path, it) }
    }
  }

  fun slowestInspections(): List<InspectionTiming> = inspections.values.sortedByDescending { it.totalMillis }

  fun indexingByPlugin(): List<IndexingTiming> = indexing.values.sortedByDescending { it.totalNanos }

  fun slowestHighlighting(): List<HighlightingTiming> = highlighting.values.sortedByDescending { it.totalMillis }

  fun clear() {
    inspections.clear()
    indexing.clear()
    highlighting.clear()
  }

  companion object {
    const val MAX_HIGHLIGHTED_FILES = 500

    fun getInstance(): InsightsStore = ApplicationManager.getApplication().getService(InsightsStore::class.java)
  }
}
