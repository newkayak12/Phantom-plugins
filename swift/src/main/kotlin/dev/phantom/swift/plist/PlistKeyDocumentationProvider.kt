// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.plist

import com.intellij.lang.documentation.AbstractDocumentationProvider
import com.intellij.lang.documentation.DocumentationMarkup
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.xml.XmlTag
import dev.phantom.swift.SwiftBundle

/**
 * Quick Documentation for common keys of Info.plist and .entitlements files, which Xcode's property list editor shows as
 * readable names. A short hover was chosen over a key/value table editor or a schema: XML property lists are not
 * JSON-schema shaped (key and value are sibling tags), so completion would need its own contributor.
 */
class PlistKeyDocumentationProvider : AbstractDocumentationProvider() {
  override fun getCustomDocumentationElement(editor: Editor, file: PsiFile, contextElement: PsiElement?, targetOffset: Int): PsiElement? =
    contextElement?.let { PsiTreeUtil.getParentOfType(it, XmlTag::class.java, false) }?.takeIf(::isPlistKey)

  override fun generateDoc(element: PsiElement?, originalElement: PsiElement?): String? {
    val tag = element as? XmlTag ?: return null
    if (!isPlistKey(tag)) return null
    val key = tag.value.trimmedText
    if (key !in KEYS) return null
    return DocumentationMarkup.DEFINITION_START + StringUtil.escapeXmlEntities(key) + DocumentationMarkup.DEFINITION_END +
      DocumentationMarkup.CONTENT_START + StringUtil.escapeXmlEntities(SwiftBundle.message("plist.key.$key")) + DocumentationMarkup.CONTENT_END
  }

  private fun isPlistKey(tag: XmlTag): Boolean =
    tag.name == "key" && tag.containingFile?.name?.substringAfterLast('.')?.lowercase() in EXTENSIONS

  internal companion object {
    private val EXTENSIONS = setOf("plist", "entitlements")

    /** The keys with a plist.key.<key> entry in SwiftBundle. */
    val KEYS = setOf(
      "CFBundleIdentifier",
      "CFBundleName",
      "CFBundleDisplayName",
      "CFBundleShortVersionString",
      "CFBundleVersion",
      "CFBundleExecutable",
      "CFBundlePackageType",
      "CFBundleIconName",
      "LSRequiresIPhoneOS",
      "UILaunchScreen",
      "UILaunchStoryboardName",
      "UIApplicationSceneManifest",
      "UISupportedInterfaceOrientations",
      "UIRequiredDeviceCapabilities",
      "UIBackgroundModes",
      "NSCameraUsageDescription",
      "NSPhotoLibraryUsageDescription",
      "NSMicrophoneUsageDescription",
      "NSLocationWhenInUseUsageDescription",
      "NSAppTransportSecurity",
      "ITSAppUsesNonExemptEncryption",
      "com.apple.security.app-sandbox",
      "com.apple.developer.associated-domains",
      "aps-environment",
    )
  }
}
