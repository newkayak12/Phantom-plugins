// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.openapi.util.JDOMUtil
import java.io.File

internal object SimulatorSchemes {
  private val skippedDirectories = setOf("node_modules", "build", "Pods", "DerivedData", "Carthage")

  enum class Product { APP, NON_APP, UNKNOWN }

  fun findContainer(directory: File, depth: Int = 3): File? {
    val candidates = containers(directory, depth)
    val workspace = candidates.singleOrNull { it.extension == "xcworkspace" }
    return workspace?.takeIf { candidates.all { candidate -> candidate.parentFile == it.parentFile } } ?: candidates.singleOrNull()
  }

  private fun containers(directory: File, depth: Int): List<File> {
    val children = directory.listFiles { file ->
      file.isDirectory && !file.name.startsWith('.') && file.name !in skippedDirectories
    }.orEmpty()
    val containers = children.filter { it.extension == "xcodeproj" || it.extension == "xcworkspace" }
    if (containers.isNotEmpty() || depth == 0) return containers
    return children.flatMap { containers(it, depth - 1) }
  }

  fun product(container: File, scheme: String): Product {
    val directory = File(container, "xcshareddata/xcschemes")
    val file = directory.listFiles()?.firstOrNull { it.name == "$scheme.xcscheme" } ?: return Product.UNKNOWN
    val root = runCatching { JDOMUtil.load(file.toPath()) }.getOrNull() ?: return Product.UNKNOWN
    val executable = root.getChild("LaunchAction")?.getChild("BuildableProductRunnable")
      ?.getChild("BuildableReference")?.getAttributeValue("BuildableName")
    if (executable?.endsWith(".app") == true) return Product.APP
    val products = root.getChild("BuildAction")?.getChild("BuildActionEntries")?.getChildren("BuildActionEntry").orEmpty()
      .mapNotNull { it.getChild("BuildableReference")?.getAttributeValue("BuildableName") }
    return when {
      products.any { it.endsWith(".app") } -> Product.APP
      executable != null || products.isNotEmpty() -> Product.NON_APP
      else -> Product.UNKNOWN
    }
  }

  fun defaultScheme(products: Map<String, Product>): String? =
    products.filterValues { it == Product.APP }.keys.singleOrNull()
}
