// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.lang.Language

object SwiftLanguage : Language("Swift") {
  private fun readResolve(): Any = SwiftLanguage
}
