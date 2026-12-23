// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.intellij.execution.lineMarker.RunLineMarkerContributor
import com.intellij.icons.AllIcons
import com.intellij.psi.PsiElement

/** Run icons on `fn main` of a Cargo binary, on #[test] functions and on test modules. */
class RustRunLineMarkerContributor : RunLineMarkerContributor() {
  override fun getInfo(element: PsiElement): Info? =
    if (RustRunTargets.testAt(element) != null || RustRunTargets.binaryAt(element) != null) {
      withExecutorActions(AllIcons.RunConfigurations.TestState.Run)
    } else {
      null
    }
}
