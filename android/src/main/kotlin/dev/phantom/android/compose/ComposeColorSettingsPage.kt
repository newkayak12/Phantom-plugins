// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android.compose

import com.intellij.openapi.fileTypes.PlainSyntaxHighlighter
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.options.colors.AttributesDescriptor
import com.intellij.openapi.options.colors.ColorDescriptor
import com.intellij.openapi.options.colors.ColorSettingsPage
import dev.phantom.android.AndroidBundle
import javax.swing.Icon

/** Settings | Editor | Color Scheme | Compose: the color of composable function calls. */
class ComposeColorSettingsPage : ColorSettingsPage {
  override fun getDisplayName(): String = AndroidBundle.message("compose.colors.title")

  override fun getIcon(): Icon? = null

  override fun getHighlighter(): SyntaxHighlighter = PlainSyntaxHighlighter()

  override fun getDemoText(): String = """
    @Composable
    fun Greeting(names: List<String>) {
        <call>Column</call> {
            <call>Text</call>("Hello")
            <call>LazyColumn</call> {
                <call>items</call>(names) { name -> <call>Text</call>(name) }
            }
        }
    }
  """.trimIndent()

  override fun getAdditionalHighlightingTagToDescriptorMap() = mapOf("call" to ComposableCallAnnotator.COMPOSABLE_CALL)

  override fun getAttributeDescriptors(): Array<AttributesDescriptor> =
    arrayOf(AttributesDescriptor(AndroidBundle.message("compose.colors.call"), ComposableCallAnnotator.COMPOSABLE_CALL))

  override fun getColorDescriptors(): Array<ColorDescriptor> = ColorDescriptor.EMPTY_ARRAY
}
