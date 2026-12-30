// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android.compose

import com.intellij.ide.plugins.PluginManagerCore
import com.intellij.openapi.extensions.PluginId
import com.intellij.openapi.module.Module
import com.intellij.openapi.projectRoots.Sdk
import com.intellij.openapi.projectRoots.impl.JavaAwareProjectJdkTableImpl
import com.intellij.openapi.roots.ContentEntry
import com.intellij.openapi.roots.ModifiableRootModel
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.DefaultLightProjectDescriptor
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

class ComposableCallAnnotatorTest : LightJavaCodeInsightFixtureTestCase() {
  override fun getProjectDescriptor() = KotlinProject

  override fun setUp() {
    super.setUp()
    // Compose's runtime and UI, as source: only the annotation and some signatures matter
    myFixture.addFileToProject("androidx/compose/runtime/Composable.kt", """
      package androidx.compose.runtime

      annotation class Composable
    """.trimIndent())
    myFixture.addFileToProject("androidx/compose/ui/Widgets.kt", """
      package androidx.compose.ui

      import androidx.compose.runtime.Composable

      @Composable fun Text(text: String) {}
      @Composable fun Column(content: @Composable () -> Unit) {}
      fun remember(value: String): String = value
    """.trimIndent())
  }

  private fun composableCalls(): List<String> =
    myFixture.doHighlighting().filter { it.forcedTextAttributesKey == ComposableCallAnnotator.COMPOSABLE_CALL }.map { it.text }

  fun testComposableCallsAreColored() {
    myFixture.configureByText("Screen.kt", """
      package app
      import androidx.compose.runtime.Composable
      import androidx.compose.ui.*

      @Composable fun Greeting(name: String) {
          val shown = remember(name)
          Column {
              Text(shown)
              println(shown)
          }
      }

      @Composable fun Screen() { Greeting("a") }
    """.trimIndent())
    assertSameElements(composableCalls(), "Column", "Text", "Greeting")
  }

  fun testFilesWithoutComposeImportsAreSkipped() {
    myFixture.configureByText("Plain.kt", """
      package app

      fun plain() { androidx.compose.ui.Text("a") }
    """.trimIndent())
    assertEmpty(composableCalls())
  }
}

/** The JDK running the tests plus the Kotlin standard library from the IDE's Kotlin plugin. */
object KotlinProject : DefaultLightProjectDescriptor() {
  override fun getSdk(): Sdk = JavaAwareProjectJdkTableImpl.getInstanceEx().internalJdk

  override fun configureModule(module: Module, model: ModifiableRootModel, contentEntry: ContentEntry) {
    super.configureModule(module, model, contentEntry)
    val plugin = requireNotNull(PluginManagerCore.getPlugin(PluginId.getId("org.jetbrains.kotlin")))
    PsiTestUtil.addLibrary(model, "kotlin-stdlib", plugin.pluginPath.resolve("kotlinc/lib").toString(), "kotlin-stdlib.jar")
  }
}
