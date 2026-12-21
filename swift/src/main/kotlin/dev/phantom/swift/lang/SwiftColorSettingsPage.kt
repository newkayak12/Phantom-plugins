// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.openapi.options.colors.AttributesDescriptor
import com.intellij.openapi.options.colors.ColorDescriptor
import com.intellij.openapi.options.colors.ColorSettingsPage
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.SwiftFileType
import dev.phantom.swift.lang.SwiftSyntaxHighlighter as S

class SwiftColorSettingsPage : ColorSettingsPage {
  override fun getDisplayName() = SwiftBundle.message("filetype.description")

  override fun getIcon() = SwiftFileType.INSTANCE.icon

  override fun getHighlighter() = S()

  override fun getAdditionalHighlightingTagToDescriptorMap() = null

  override fun getColorDescriptors(): Array<ColorDescriptor> = ColorDescriptor.EMPTY_ARRAY

  override fun getAttributeDescriptors() = DESCRIPTORS

  override fun getDemoText() =
    """
    import Foundation

    /// A greeting with a name.
    @MainActor
    struct Greeter {
      let name: String
      var count = 0x1F + 1_000 + 2.5e3

      mutating func greet() -> String {
        count += 1 // one more
        /* nested /* block */ comment */
        return "Hello, \(name)!\n" + #"raw \d+"#
      }
    }

    #if os(macOS)
    let text = ""${'"'}
      Multi-line \(Greeter(name: "x").name)
      ""${'"'}
    #endif
    """.trimIndent()

  private companion object {
    val DESCRIPTORS = arrayOf(
      AttributesDescriptor(SwiftBundle.message("color.keyword"), S.KEYWORD),
      AttributesDescriptor(SwiftBundle.message("color.string"), S.STRING),
      AttributesDescriptor(SwiftBundle.message("color.escape"), S.ESCAPE),
      AttributesDescriptor(SwiftBundle.message("color.interpolation"), S.INTERPOLATION),
      AttributesDescriptor(SwiftBundle.message("color.number"), S.NUMBER),
      AttributesDescriptor(SwiftBundle.message("color.lineComment"), S.LINE_COMMENT),
      AttributesDescriptor(SwiftBundle.message("color.blockComment"), S.BLOCK_COMMENT),
      AttributesDescriptor(SwiftBundle.message("color.docComment"), S.DOC_COMMENT),
      AttributesDescriptor(SwiftBundle.message("color.attribute"), S.ATTRIBUTE),
      AttributesDescriptor(SwiftBundle.message("color.directive"), S.DIRECTIVE),
      AttributesDescriptor(SwiftBundle.message("color.identifier"), S.IDENTIFIER),
      AttributesDescriptor(SwiftBundle.message("color.operator"), S.OPERATOR),
      AttributesDescriptor(SwiftBundle.message("color.parentheses"), S.PARENTHESES),
      AttributesDescriptor(SwiftBundle.message("color.braces"), S.BRACES),
      AttributesDescriptor(SwiftBundle.message("color.brackets"), S.BRACKETS),
      AttributesDescriptor(SwiftBundle.message("color.comma"), S.COMMA),
      AttributesDescriptor(SwiftBundle.message("color.semicolon"), S.SEMICOLON),
      AttributesDescriptor(SwiftBundle.message("color.dot"), S.DOT),
      AttributesDescriptor(SwiftBundle.message("color.badCharacter"), S.BAD_CHARACTER),
    )
  }
}
