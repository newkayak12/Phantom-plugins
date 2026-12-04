// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.iconpack

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class IconPackConfigurableTest : BasePlatformTestCase() {
  override fun tearDown() {
    try {
      IconPackSettings.getInstance().style = IconStyle.MATERIAL
    } finally {
      super.tearDown()
    }
  }

  fun testApplyWithoutChangesKeepsTheChosenStyle() {
    IconPackSettings.getInstance().style = IconStyle.MINIMAL
    val configurable = IconPackConfigurable()
    try {
      configurable.createComponent()
      configurable.reset()
      assertFalse(configurable.isModified)
      configurable.apply()
      assertEquals(IconStyle.MINIMAL, IconPackSettings.getInstance().style)
    } finally {
      configurable.disposeUIResources()
    }
  }

  fun testResetReadsTheCurrentSettings() {
    val configurable = IconPackConfigurable()
    try {
      configurable.createComponent()
      IconPackSettings.getInstance().style = IconStyle.OUTLINE
      configurable.reset()
      assertFalse(configurable.isModified)
      configurable.apply()
      assertEquals(IconStyle.OUTLINE, IconPackSettings.getInstance().style)
    } finally {
      configurable.disposeUIResources()
    }
  }
}
