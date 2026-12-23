// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.lang

import com.intellij.lang.Language

object RustLanguage : Language("Rust") {
  private fun readResolve(): Any = RustLanguage
}
