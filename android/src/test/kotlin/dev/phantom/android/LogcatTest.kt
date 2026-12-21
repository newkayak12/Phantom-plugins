// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.testFramework.UsefulTestCase

/** Lines recorded from `adb logcat -v threadtime` on an API 35 emulator. */
class LogcatTest : UsefulTestCase() {
  private val warning = LogcatParser.parse("12-21 06:15:11.831  1234  1250 W ActivityManager: Slow operation: 52ms\r\n")!!
  private val debug = LogcatParser.parse("12-21 06:15:12.004  4321  4321 D MyApp   : clicked Save")!!

  fun testThreadtimeLineIsParsed() {
    assertEquals(LogcatLine("12-21 06:15:11.831", 1234, 1250, 'W', "ActivityManager", "Slow operation: 52ms"), warning)
    assertEquals("MyApp", debug.tag)
    assertEquals("clicked Save", debug.message)
    assertNull(LogcatParser.parse("--------- beginning of main"))
  }

  fun testFilterByLevelPidAndText() {
    assertTrue(LogcatFilter().accepts(debug))
    assertFalse(LogcatFilter(minLevel = 'I').accepts(debug))
    assertTrue(LogcatFilter(minLevel = 'I').accepts(warning))
    assertTrue(LogcatFilter(pid = 4321).accepts(debug))
    assertFalse(LogcatFilter(pid = 4321).accepts(warning))
    assertTrue(LogcatFilter(text = "save").accepts(debug))
    assertTrue(LogcatFilter(text = "activitymanager").accepts(warning))
    assertFalse(LogcatFilter(text = "save").accepts(warning))
  }
}
