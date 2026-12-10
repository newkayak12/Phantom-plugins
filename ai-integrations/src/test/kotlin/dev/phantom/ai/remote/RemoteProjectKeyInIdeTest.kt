// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.remote

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class RemoteProjectKeyInIdeTest : BasePlatformTestCase() {
  // the remote API keeps only the key; a project that is no longer open resolves to nothing instead of being held
  fun testProjectResolvesByKeyOnlyWhileOpen() {
    assertSame(project, openProject(project.locationHash, listOf(project)))
    assertNull(openProject(project.locationHash, emptyList()))
    assertNull(openProject("closed-project", listOf(project)))
  }
}
