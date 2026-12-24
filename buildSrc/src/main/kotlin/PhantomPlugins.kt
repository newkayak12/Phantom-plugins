// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
import groovy.json.JsonSlurper
import org.gradle.api.Project
import org.jetbrains.intellij.platform.gradle.extensions.IntelliJPlatformDependenciesExtension
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

/**
 * A plugin IntelliJ Community bundles, by its IntelliJ id. Phantom stopped bundling some of them (Java, Kotlin, Gradle,
 * Groovy, JUnit and others from 262.261126 on): it installs them into the user's plugin directory, where
 * bundledPlugin() cannot find them. Against such a Phantom the installed copy is used, found by its id or alias.
 */
fun IntelliJPlatformDependenciesExtension.phantomPlugin(project: Project, id: String, test: Boolean = false) {
  val installed = installedPlugin(project, id)
  when {
    installed == null && test -> testBundledPlugin(id)
    installed == null -> bundledPlugin(id)
    test -> testLocalPlugin(installed)
    else -> localPlugin(installed)
  }
}

/** The directory of a plugin by IntelliJ id: the installed copy, or [bundledName] under the platform's plugins/. */
fun phantomPluginDirectory(project: Project, id: String, platformPath: java.nio.file.Path, bundledName: String): File =
  installedPlugin(project, id)?.let(::File) ?: platformPath.resolve("plugins/$bundledName").toFile()

/** Whether the platform bundles the plugin, so that its content modules are bundled modules too. */
fun phantomBundles(project: Project, id: String): Boolean = installedPlugin(project, id) == null

// null when the platform bundles the plugin: IntelliJ Community (-PplatformFromRepository, platformFromRepositoryFor) or
// a Phantom whose product-info.json lists it; -PphantomPluginsDirectory overrides where installed plugins are looked up
private fun installedPlugin(project: Project, id: String): String? {
  val providers = project.providers
  val fromRepositoryFor = providers.gradleProperty("platformFromRepositoryFor").orNull.orEmpty().split(',').map { it.trim() }
  if (providers.gradleProperty("platformFromRepository").isPresent || project.name in fromRepositoryFor) return null
  val phantom = providers.gradleProperty("phantomIde").get()
  if (id in PhantomPlugins.bundled(phantom)) return null
  val directory = providers.gradleProperty("phantomPluginsDirectory")
    .orElse(System.getProperty("user.home") + "/Library/Application Support/Phantom/PhantomIDEA/plugins").get()
  // Not installed either: bundledPlugin() fails with its own message, and only for the projects that need the plugin
  return PhantomPlugins.installed(directory)[id]
}

// Read once per Gradle daemon and path; the projects of one build ask for the same few ids
private object PhantomPlugins {
  private val bundled = ConcurrentHashMap<String, Set<String>>()
  private val installed = ConcurrentHashMap<String, Map<String, String>>()

  fun bundled(phantom: String): Set<String> = bundled.computeIfAbsent(phantom) {
    val info = File(phantom, "Contents/Resources/product-info.json")
    if (!info.isFile) return@computeIfAbsent emptySet()
    val json = JsonSlurper().parse(info) as Map<*, *>
    ((json["bundledPlugins"] as? List<*>).orEmpty() + (json["modules"] as? List<*>).orEmpty()).map { it.toString() }.toSet()
  }

  // id and every <module value="..."/> alias -> plugin directory
  fun installed(directory: String): Map<String, String> = installed.computeIfAbsent(directory) {
    val result = HashMap<String, String>()
    for (plugin in File(directory).listFiles().orEmpty().filter { it.isDirectory }) {
      val xml = File(plugin, "lib").listFiles { f -> f.name.endsWith(".jar") }.orEmpty().firstNotNullOfOrNull { jar ->
        ZipFile(jar).use { zip -> zip.getEntry("META-INF/plugin.xml")?.let { zip.getInputStream(it).reader().readText() } }
      } ?: continue
      val ids = listOfNotNull(Regex("<id>([^<]+)</id>").find(xml)?.groupValues?.get(1)) +
        Regex("<module value=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }
      for (i in ids) result.putIfAbsent(i.trim(), plugin.absolutePath)
    }
    result
  }
}
