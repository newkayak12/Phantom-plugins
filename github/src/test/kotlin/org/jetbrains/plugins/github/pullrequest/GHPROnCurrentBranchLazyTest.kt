// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package org.jetbrains.plugins.github.pullrequest

import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.components.serviceIfCreated
import com.intellij.testFramework.TestActionEvent
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.jetbrains.plugins.github.pullrequest.ui.review.GHPROnCurrentBranchService

class GHPROnCurrentBranchLazyTest : BasePlatformTestCase() {
  fun `test branch actions do not connect to GitHub before pull requests are used`() {
    for (action in listOf(GHPROnCurrentBranchService.ShowAction(), GHPROnCurrentBranchService.UpdateAction())) {
      val event = TestActionEvent.createTestEvent(action, SimpleDataContext.getProjectContext(project))
      action.update(event)
      assertFalse(event.presentation.isEnabledAndVisible)
    }
    assertNull(project.serviceIfCreated<GHPROnCurrentBranchService>())
    assertNull(project.serviceIfCreated<GHRepositoryConnectionManager>())
  }
}
