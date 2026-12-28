// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.realide.probe

import com.intellij.ide.plugins.PluginManagerCore
import com.intellij.openapi.application.smartReadAction
import com.intellij.openapi.extensions.PluginId
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.impl.cache.impl.id.IdIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.PsiSearchHelper
import com.intellij.psi.search.PsiShortNamesCache
import com.intellij.psi.stubs.StubTreeLoader
import com.intellij.util.Processor
import com.intellij.util.indexing.FileBasedIndex
import com.intellij.util.indexing.IdFilter
import kotlinx.coroutines.delay
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * Local shared index in a real IDE: once the opened checkout is smart and stays smart, class and word lookups must find
 * files of this checkout, sampled sources must have IdIndex data and a stub, and class-name listing is timed.
 * Class and word names come from -Dphantom.probe.lsi.classes / .words (comma-separated).
 */
internal object LsiScenario : ProbeScenario {
  override suspend fun run(ctx: ProbeContext) {
    val project = ctx.project
    val quietMs = java.lang.Long.getLong("phantom.probe.lsi.quiet.ms", 90_000L)
    val t0 = System.currentTimeMillis()
    var smartSince = -1L
    while (true) {
      val now = System.currentTimeMillis()
      // A Gradle sync is a background process that does not keep the project dumb all the time; under load it can
      // outlast the quiet period, and quitting during it leaves an incomplete project model behind.
      val busy = DumbService.getInstance(project).isDumb || ctx.edt {
        (com.intellij.openapi.wm.WindowManager.getInstance().getStatusBar(project) as? com.intellij.openapi.wm.ex.StatusBarEx)
          ?.backgroundProcessModels?.isNotEmpty() == true
      }
      if (busy) smartSince = -1L else if (smartSince < 0) smartSince = now
      if (smartSince >= 0 && now - smartSince >= quietMs) break
      delay(500)
    }
    ctx.report.step("smart", mapOf("smart" to true), mapOf("smart" to true, "waitedMs" to System.currentTimeMillis() - t0))
    // Lookups need the imported project model: a session killed during its first Gradle sync leaves none behind.
    ctx.report.step("model", emptyMap(), smartReadAction(project) {
      mapOf("modules" to com.intellij.openapi.module.ModuleManager.getInstance(project).modules.size,
            "sourceRoots" to com.intellij.openapi.roots.ProjectRootManager.getInstance(project).contentSourceRoots.size)
    })

    val base = project.basePath!!
    val roots = setOf(base, Path.of(base).toRealPath().toString()).map { "$it/" }
    fun inside(path: String) = roots.any { path.startsWith(it) }
    val scope = GlobalSearchScope.projectScope(project)
    val cache = PsiShortNamesCache.getInstance(project)

    for (name in list("phantom.probe.lsi.classes")) {
      val paths = smartReadAction(project) { cache.getClassesByName(name, scope).mapNotNull { it.containingFile?.virtualFile?.path } }
      ctx.report.step("class.$name", mapOf("found" to true, "inside" to true),
                      mapOf("found" to paths.isNotEmpty(), "inside" to paths.all(::inside), "paths" to paths))
    }
    for (word in list("phantom.probe.lsi.words")) {
      val files = ConcurrentHashMap.newKeySet<String>()
      smartReadAction(project) {
        PsiSearchHelper.getInstance(project).processAllFilesWithWord(word, scope, Processor { f -> f.virtualFile?.path?.let(files::add); true }, true)
      }
      ctx.report.step("word.$word", mapOf("found" to true, "inside" to true),
                      mapOf("found" to files.isNotEmpty(), "inside" to files.all(::inside), "files" to files.size))
    }

    val sources = smartReadAction(project) {
      val all = ArrayList<VirtualFile>()
      ProjectFileIndex.getInstance(project).iterateContent { f ->
        // Files outside source roots (testData) get no Java or Kotlin stubs, with or without the local shared index.
        if (!f.isDirectory && (f.name.endsWith(".kt") || f.name.endsWith(".java")) && inside(f.path) &&
            ProjectFileIndex.getInstance(project).isInSourceContent(f)) all += f
        true
      }
      all.sortedBy { it.path }
    }
    val step = maxOf(1, sources.size / 200)
    val sample = sources.filterIndexed { i, _ -> i % step == 0 }.take(200)
    val noIds = ArrayList<String>()
    val noStub = ArrayList<String>()
    for (f in sample) {
      smartReadAction(project) {
        if (FileBasedIndex.getInstance().getFileData(IdIndex.NAME, f, project).isEmpty()) noIds += f.path
        if (StubTreeLoader.getInstance().readFromVFile(project, f) == null) noStub += f.path
      }
    }
    ctx.report.step("sample", mapOf("emptyIdIndex" to 0, "noStub" to 0),
                    mapOf("emptyIdIndex" to noIds.size, "noStub" to noStub.size, "sampled" to sample.size, "sources" to sources.size,
                          "noIdsFiles" to noIds.take(10).map { explain(it, "IdIndex") }, "noStubFiles" to noStub.take(10).map { explain(it, "Stubs") }))

    val processTimes = ArrayList<Long>()
    var processNames = 0
    val allTimes = ArrayList<Long>()
    var allNames = 0
    repeat(RUNS) {
      smartReadAction(project) {
        val names = HashSet<String>()
        val start = System.nanoTime()
        cache.processAllClassNames(Processor { names.add(it); true }, scope, IdFilter.getProjectIdFilter(project, false))
        processTimes += (System.nanoTime() - start) / 1_000_000
        processNames = names.size
        val start2 = System.nanoTime()
        allNames = cache.allClassNames.size
        allTimes += (System.nanoTime() - start2) / 1_000_000
      }
    }
    ctx.report.step("timing", emptyMap(), mapOf(
      "processAllClassNamesMedianMs" to processTimes.sorted()[RUNS / 2], "processAllClassNamesMinMs" to processTimes.min(), "processAllClassNamesMs" to processTimes, "processAllClassNamesCount" to processNames,
      "getAllClassNamesMedianMs" to allTimes.sorted()[RUNS / 2], "getAllClassNamesMinMs" to allTimes.min(), "getAllClassNamesMs" to allTimes, "getAllClassNamesCount" to allNames,
    ))
    val counts = aliasCounts()
    ctx.report.step("aliases", emptyMap(), counts)
    // -Dphantom.probe.lsi.aliased=true: this checkout is a clone of one indexed before, so its sources must read that
    // checkout's IdIndex data and stubs instead of indexing them again.
    if (java.lang.Boolean.getBoolean("phantom.probe.lsi.aliased")) {
      fun aliases(index: String) = ((counts[index] as? Map<*, *>)?.get("aliases") as? Int) ?: 0
      ctx.report.step("aliased", mapOf("idIndex" to true, "stubs" to true),
                      mapOf("idIndex" to (aliases("IdIndex") >= sources.size), "stubs" to (aliases("Stubs") >= sources.size)))
    }
  }

  // A failing file: its id, the donor the local shared index records for it (if any) and the donor's path.
  private fun explain(path: String, index: String): Map<String, Any?> {
    val file = com.intellij.openapi.vfs.LocalFileSystem.getInstance().findFileByPath(path) as? com.intellij.openapi.vfs.VirtualFileWithId
    val id = file?.id
    val donor = id?.let { donorOf(index, it) }
    val donorPath = donor?.let { com.intellij.openapi.vfs.newvfs.persistent.PersistentFS.getInstance().findFileById(it)?.path }
    return mapOf("path" to path, "id" to id, "donor" to donor, "donorPath" to donorPath)
  }

  private fun donorOf(index: String, id: Int): Int? = runCatching {
    val loader = PluginManagerCore.getPlugin(PluginId.getId("dev.phantom.local-shared-index"))?.pluginClassLoader ?: return null
    val registry = loader.loadClass("dev.phantom.localsharedindex.AliasRegistry")
    val aliases = registry.getMethod("of", String::class.java).invoke(registry.getField("INSTANCE").get(null), index)
    aliases.javaClass.getMethod("donorOf", Int::class.javaPrimitiveType).invoke(aliases, id) as Int?
  }.getOrNull()

  // The machine runs other IDEs: more runs than the median of 5 so that the minimum means something.
  private const val RUNS = 11

  private fun list(key: String) = System.getProperty(key).orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

  // AliasRegistry is internal to the local shared index plugin: read through its class loader, skipped when absent.
  private fun aliasCounts(): Map<String, Any?> = runCatching {
    val loader = PluginManagerCore.getPlugin(PluginId.getId("dev.phantom.local-shared-index"))?.pluginClassLoader
      ?: return mapOf("plugin" to false)
    val registry = loader.loadClass("dev.phantom.localsharedindex.AliasRegistry")
    val byIndex = registry.getDeclaredField("byIndex").apply { isAccessible = true }.get(registry.getField("INSTANCE").get(null)) as Map<*, *>
    byIndex.entries.associate { (name, aliases) ->
      fun size(field: String) = (aliases!!.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(aliases) as Map<*, *>).size
      name.toString() to mapOf("aliases" to size("donorOfAlias"), "donors" to size("donorByKey"))
    }
  }.getOrElse { mapOf("error" to it.toString()) }
}
