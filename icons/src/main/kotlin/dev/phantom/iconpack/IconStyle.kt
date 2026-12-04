// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.iconpack

/** A drawing of the file and folder icons; each has one SVG per Material icon name in [directory]. */
enum class IconStyle(val directory: String, val messageKey: String) {
  MATERIAL("material", "settings.style.material"),
  OUTLINE("outline", "settings.style.outline"),
  MINIMAL("minimal", "settings.style.minimal");

  fun resourcePath(iconName: String): String = "/icons/$directory/$iconName.svg"
}
