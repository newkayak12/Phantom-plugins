// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

data class LogcatLine(val time: String, val pid: Int, val tid: Int, val level: Char, val tag: String, val message: String) {
  override fun toString() = "$time $pid-$tid $level $tag: $message"
}

/** `adb logcat -v threadtime` lines; "--------- beginning of main" and other non-entries give null. */
object LogcatParser {
  private val LINE = Regex("""^(\d\d-\d\d \d\d:\d\d:\d\d\.\d+)\s+(\d+)\s+(\d+)\s+([VDIWEFA])\s+(.*?)\s*: ?(.*)$""")

  fun parse(line: String): LogcatLine? = LINE.matchEntire(line.trimEnd('\r', '\n'))?.groupValues?.let { g ->
    LogcatLine(g[1], g[2].toInt(), g[3].toInt(), g[4][0], g[5], g[6])
  }
}

/** Levels in logcat's order, so "W" keeps warnings, errors, fatal and assert lines. */
data class LogcatFilter(val minLevel: Char = 'V', val pid: Int? = null, val text: String = "") {
  fun accepts(line: LogcatLine): Boolean =
    LEVELS.indexOf(line.level) >= LEVELS.indexOf(minLevel) &&
      (pid == null || line.pid == pid) &&
      (text.isEmpty() || line.tag.contains(text, ignoreCase = true) || line.message.contains(text, ignoreCase = true))

  companion object {
    const val LEVELS = "VDIWEFA"
  }
}
