// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.lang

import com.intellij.openapi.options.colors.AttributesDescriptor
import com.intellij.openapi.options.colors.ColorDescriptor
import com.intellij.openapi.options.colors.ColorSettingsPage
import dev.phantom.rust.RustBundle
import dev.phantom.rust.RustFileType
import dev.phantom.rust.lang.RustSyntaxHighlighter as S

class RustColorSettingsPage : ColorSettingsPage {
  override fun getDisplayName() = RustBundle.message("filetype.description")

  override fun getIcon() = RustFileType.INSTANCE.icon

  override fun getHighlighter() = S()

  override fun getAdditionalHighlightingTagToDescriptorMap() = null

  override fun getColorDescriptors(): Array<ColorDescriptor> = ColorDescriptor.EMPTY_ARRAY

  override fun getAttributeDescriptors() = DESCRIPTORS

  override fun getDemoText() =
    """
    //! A greeting crate.
    use std::fmt;

    /// A greeting with a name.
    #[derive(Debug, Clone)]
    pub struct Greeter<'a> {
        name: &'a str,
        count: u32,
    }

    impl<'a> Greeter<'a> {
        pub fn greet(&mut self) -> String {
            self.count += 0x1F + 1_000u32; // one more
            /* nested /* block */ comment */
            let raw = r#"raw "quoted" text"#;
            format!("Hello, {}!\n{} {}", self.name, raw, b'x' as char)
        }
    }
    """.trimIndent()

  private companion object {
    val DESCRIPTORS = arrayOf(
      AttributesDescriptor(RustBundle.message("color.keyword"), S.KEYWORD),
      AttributesDescriptor(RustBundle.message("color.string"), S.STRING),
      AttributesDescriptor(RustBundle.message("color.escape"), S.ESCAPE),
      AttributesDescriptor(RustBundle.message("color.char"), S.CHAR),
      AttributesDescriptor(RustBundle.message("color.lifetime"), S.LIFETIME),
      AttributesDescriptor(RustBundle.message("color.number"), S.NUMBER),
      AttributesDescriptor(RustBundle.message("color.lineComment"), S.LINE_COMMENT),
      AttributesDescriptor(RustBundle.message("color.blockComment"), S.BLOCK_COMMENT),
      AttributesDescriptor(RustBundle.message("color.docComment"), S.DOC_COMMENT),
      AttributesDescriptor(RustBundle.message("color.attribute"), S.ATTRIBUTE),
      AttributesDescriptor(RustBundle.message("color.macro"), S.MACRO),
      AttributesDescriptor(RustBundle.message("color.identifier"), S.IDENTIFIER),
      AttributesDescriptor(RustBundle.message("color.operator"), S.OPERATOR),
      AttributesDescriptor(RustBundle.message("color.parentheses"), S.PARENTHESES),
      AttributesDescriptor(RustBundle.message("color.braces"), S.BRACES),
      AttributesDescriptor(RustBundle.message("color.brackets"), S.BRACKETS),
      AttributesDescriptor(RustBundle.message("color.comma"), S.COMMA),
      AttributesDescriptor(RustBundle.message("color.semicolon"), S.SEMICOLON),
      AttributesDescriptor(RustBundle.message("color.dot"), S.DOT),
      AttributesDescriptor(RustBundle.message("color.badCharacter"), S.BAD_CHARACTER),
    )
  }
}
