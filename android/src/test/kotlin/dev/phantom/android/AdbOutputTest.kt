// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.testFramework.UsefulTestCase

/** The inputs are output recorded from adb 35 and emulator 35. */
class AdbOutputTest : UsefulTestCase() {
  fun testDevicesListSkipsHeaderAndDaemonNotices() {
    val text = """
      * daemon not running; starting now at tcp:5037
      * daemon started successfully
      List of devices attached
      emulator-5554          device product:sdk_gphone64_arm64 model:sdk_gphone64_arm64 device:emu64a transport_id:1
      R58M12345AB            unauthorized usb:1-1 transport_id:2
      192.168.0.7:37425      offline

    """.trimIndent()
    assertEquals(
      listOf(
        AdbDevice("emulator-5554", "device", "sdk gphone64 arm64"),
        AdbDevice("R58M12345AB", "unauthorized", null),
        AdbDevice("192.168.0.7:37425", "offline", null),
      ),
      AdbOutput.parseDevices(text),
    )
    assertTrue(AdbOutput.parseDevices(text)[0].isEmulator)
    assertEmpty(AdbOutput.parseDevices("List of devices attached\n\n"))
  }

  fun testAvdListIgnoresEmulatorLogLines() {
    val text = "INFO    | Storing crashdata in: /tmp/android-me/emu-crash-35.1.20.db\nPixel_8_API_35\nMedium_Phone_API_34\n"
    assertEquals(listOf("Pixel_8_API_35", "Medium_Phone_API_34"), AdbOutput.parseAvds(text))
  }

  fun testAvdNameOfARunningEmulator() {
    assertEquals("Pixel_8_API_35", AdbOutput.parseAvdName("Pixel_8_API_35\r\nOK\r\n"))
    assertNull(AdbOutput.parseAvdName("OK\n"))
  }
}
