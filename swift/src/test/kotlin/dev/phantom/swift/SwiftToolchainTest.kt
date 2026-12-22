// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.openapi.util.SystemInfo
import junit.framework.TestCase

class SwiftToolchainTest : TestCase() {
  // A miss used to be cached as an empty path for the whole IDE session, so a tool installed later was never found
  fun testMissingToolIsNotCached() {
    if (!SystemInfo.isMac) return
    assertNull(SwiftToolchain.find("phantom-no-such-swift-tool", null))
    assertFalse(SwiftToolchain.xcrunCache.containsKey("phantom-no-such-swift-tool"))
  }
}
