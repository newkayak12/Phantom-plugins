// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.iconpack

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class IconStyleTest : BasePlatformTestCase() {
  override fun tearDown() {
    try {
      IconPackSettings.getInstance().style = IconStyle.MATERIAL
    } finally {
      super.tearDown()
    }
  }

  fun testMaterialIsTheDefault() {
    assertEquals(IconStyle.MATERIAL, IconPackState().style)
  }

  fun testStyleChoosesTheIconFolder() {
    assertEquals("/icons/material/kotlin.svg", IconStyle.MATERIAL.resourcePath("kotlin"))
    assertEquals("/icons/outline/kotlin.svg", IconStyle.OUTLINE.resourcePath("kotlin"))
    assertEquals("/icons/minimal/folder-src.svg", IconStyle.MINIMAL.resourcePath("folder-src"))
  }

  fun testSettingsKeepTheChosenStyle() {
    val settings = IconPackSettings.getInstance()
    settings.style = IconStyle.MINIMAL
    val copy = IconPackSettings()
    copy.loadState(settings.state)
    assertEquals(IconStyle.MINIMAL, copy.style)
  }

  /** Every icon the rule table can name exists in every style, with a dark variant for the drawn ones. */
  fun testEveryStyleDrawsEveryIcon() {
    val names = javaClass.getResourceAsStream("/icons/material/mapping.txt")!!.bufferedReader().readLines()
      .filter { !it.startsWith('#') && it.isNotBlank() }
      .flatMap { line -> line.split(' ').let { if (it[0] == "default") it.drop(1) else listOf(it[2]) } }
      .toSet()
    val missing = IconStyle.entries.flatMap { style ->
      names.flatMap { name ->
        val paths = listOf(style.resourcePath(name)) +
          if (style == IconStyle.MATERIAL) emptyList() else listOf("/icons/${style.directory}/${name}_dark.svg")
        paths.filter { javaClass.getResource(it) == null }
      }
    }
    assertEmpty(missing)
  }
}
