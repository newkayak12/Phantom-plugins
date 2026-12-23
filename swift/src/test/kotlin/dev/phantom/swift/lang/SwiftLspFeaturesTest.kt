// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.lang.folding.LanguageFolding
import com.intellij.lang.parameterInfo.LanguageParameterInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.redhat.devtools.lsp4ij.features.foldingRange.LSPFoldingRangeBuilder
import com.redhat.devtools.lsp4ij.features.signatureHelp.LSPParameterInfoHandler

class SwiftLspFeaturesTest : BasePlatformTestCase() {
  // LSP4IJ declares these only for TEXT and textmate, so Swift files would have no folding or parameter info without them
  fun testFoldingAndSignatureHelpComeFromSourceKitLsp() {
    assertTrue(LanguageFolding.INSTANCE.allForLanguage(SwiftLanguage).any { it is LSPFoldingRangeBuilder })
    assertTrue(LanguageParameterInfo.INSTANCE.allForLanguage(SwiftLanguage).any { it is LSPParameterInfoHandler })
  }
}
