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

  fun testStyleSwitchChangesJavaAndKotlinIcons() {
    assertEquals("/icons/phantom/kotlin-class.svg", IconStyle.MATERIAL.kindResourcePath("kotlin-class"))
    assertEquals("/icons/phantom/java-enum.svg", IconStyle.MATERIAL.kindResourcePath("java-enum"))
    assertEquals("/icons/outline/kotlin.svg", IconStyle.OUTLINE.kindResourcePath("kotlin-class"))
    assertEquals("/icons/outline/java.svg", IconStyle.OUTLINE.kindResourcePath("java-enum"))
    assertEquals("/icons/minimal/java.svg", IconStyle.MINIMAL.kindResourcePath("java-file"))
    assertEquals("/icons/minimal/kotlin.svg", IconStyle.MINIMAL.kindResourcePath("kotlin-object"))
    // the kind icons the providers load follow the chosen style
    IconPackSettings.getInstance().style = IconStyle.OUTLINE
    assertNotNull(javaClass.getResource(IconPackSettings.getInstance().style.kindResourcePath("kotlin-data")))
    assertNotNull(javaClass.getResource(IconPackSettings.getInstance().style.kindResourcePath("java-record")))
  }

  fun testStyleSwitchChangesPlainFileAndFolderIcons() {
    val fileIcon = MaterialIcons.iconName("notes.txt")!!
    val folder = myFixture.tempDirFixture.findOrCreateDir("docs")
    val folderIcon = MaterialIcons.folderIconName(folder, null)!!
    val paths = IconStyle.entries.map { listOf(it.resourcePath(fileIcon), it.resourcePath(folderIcon)) }
    assertEquals(listOf("/icons/material/$fileIcon.svg", "/icons/material/$folderIcon.svg"), paths[0])
    assertEquals(listOf("/icons/outline/$fileIcon.svg", "/icons/outline/$folderIcon.svg"), paths[1])
    assertEquals(listOf("/icons/minimal/$fileIcon.svg", "/icons/minimal/$folderIcon.svg"), paths[2])
    paths.flatten().forEach { assertNotNull(it, javaClass.getResource(it)) }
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
