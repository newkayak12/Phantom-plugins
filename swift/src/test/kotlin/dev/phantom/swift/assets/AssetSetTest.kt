// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.assets

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.awt.Color

class AssetSetTest : BasePlatformTestCase() {
  fun testImagesAreLabelledByIdiomScaleAndAppearance() {
    val set = AssetSets.parse(
      """
      {"images": [
        {"filename": "logo.png", "idiom": "universal", "scale": "2x"},
        {"idiom": "universal", "scale": "3x", "appearances": [{"appearance": "luminosity", "value": "dark"}]},
        {"filename": "icon.png", "idiom": "iphone", "size": "60x60", "scale": "2x"}
      ], "info": {"author": "xcode", "version": 1}}
      """.trimIndent(),
    )
    assertEquals(
      listOf(AssetImage("logo.png", "universal 2x"), AssetImage(null, "universal 3x dark"), AssetImage("icon.png", "iphone 60pt 2x")),
      set.images,
    )
  }

  fun testColorComponentsInEveryNotationXcodeWrites() {
    val set = AssetSets.parse(
      """
      {"colors": [
        {"idiom": "universal", "color": {"color-space": "srgb", "components": {"red": "1.000", "green": "0.500", "blue": "0.000", "alpha": "1.000"}}},
        {"idiom": "universal", "appearances": [{"appearance": "luminosity", "value": "dark"}],
         "color": {"color-space": "display-p3", "components": {"red": "0xFF", "green": "128", "blue": "0x00", "alpha": "0.500"}}},
        {"idiom": "universal", "color": {"color-space": "gray-gamma-22", "components": {"white": "0.000", "alpha": "1.000"}}},
        {"idiom": "universal", "color": {"platform": "ios", "reference": "systemBlueColor"}}
      ]}
      """.trimIndent(),
    )
    assertEquals(listOf("universal", "universal dark", "universal"), set.colors.map { it.label })
    assertEquals(Color(255, 128, 0), set.colors[0].color)
    assertEquals(Color(255, 128, 0, 128), set.colors[1].color)
    assertEquals(Color.BLACK, set.colors[2].color)
  }

  fun testBrokenJsonGivesAnEmptySet() {
    assertEquals(AssetSet(emptyList(), emptyList()), AssetSets.parse("{"))
  }

  fun testPreviewOpensOnlyForContentsJsonOfASet() {
    val provider = AssetSetEditorProvider()
    val inSet = myFixture.addFileToProject("Assets.xcassets/Logo.imageset/Contents.json", "{}").virtualFile
    val inColor = myFixture.addFileToProject("Assets.xcassets/Accent.colorset/Contents.json", "{}").virtualFile
    val catalog = myFixture.addFileToProject("Assets.xcassets/Contents.json", "{}").virtualFile
    val other = myFixture.addFileToProject("Logo.imageset/other.json", "{}").virtualFile
    assertTrue(provider.accept(project, inSet))
    assertTrue(provider.accept(project, inColor))
    assertFalse(provider.accept(project, catalog))
    assertFalse(provider.accept(project, other))
  }
}
