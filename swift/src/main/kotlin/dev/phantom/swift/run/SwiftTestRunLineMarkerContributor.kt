// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.lineMarker.RunLineMarkerContributor
import com.intellij.icons.AllIcons
import com.intellij.psi.PsiElement

/**
 * Run icons on XCTestCase classes, their test methods and swift-testing @Test functions, as Xcode's test diamonds, and
 * on the `@main` or main.swift of a package's executable target.
 */
class SwiftTestRunLineMarkerContributor : RunLineMarkerContributor() {
  override fun getInfo(element: PsiElement): Info? =
    if (SwiftTestDeclarations.at(element) != null || SwiftExecutableTargets.at(element) != null) {
      withExecutorActions(AllIcons.RunConfigurations.TestState.Run)
    } else {
      null
    }
}
