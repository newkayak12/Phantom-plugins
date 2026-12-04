// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.iconpack

/** A drawing of the file and folder icons; each has one SVG per Material icon name in [directory]. */
enum class IconStyle(val directory: String, val messageKey: String) {
  MATERIAL("material", "settings.style.material"),
  OUTLINE("outline", "settings.style.outline"),
  MINIMAL("minimal", "settings.style.minimal");

  fun resourcePath(iconName: String): String = "/icons/$directory/$iconName.svg"

  /**
   * The icon for a Java or Kotlin class kind such as `java-enum`: Phantom's own kind icons under Material. Outline and
   * Minimal draw no kinds, so classes and the files that show as them take the style's language icon (`java`, `kotlin`).
   */
  fun kindResourcePath(kindName: String): String =
    if (this == MATERIAL) "/icons/phantom/$kindName.svg" else resourcePath(kindName.substringBefore('-'))
}
