// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.xcode

import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.jetbrains.jsonSchema.extension.JsonSchemaFileProvider
import com.jetbrains.jsonSchema.extension.JsonSchemaProviderFactory
import com.jetbrains.jsonSchema.extension.SchemaType
import dev.phantom.swift.SwiftBundle

/**
 * A schema for XcodeGen's project.yml, so the YAML plugin completes and checks its keys. The schema is written for
 * Phantom from XcodeGen's ProjectSpec.md and covers the common keys; it is registered only when the JSON plugin is
 * present (swift-json.xml).
 */
class XcodeGenSchemaProviderFactory : JsonSchemaProviderFactory {
  override fun getProviders(project: Project): List<JsonSchemaFileProvider> = listOf(Provider)

  private object Provider : JsonSchemaFileProvider {
    override fun isAvailable(file: VirtualFile): Boolean = isXcodeGenSpec(file)

    override fun getName(): String = SwiftBundle.message("xcodegen.schema")

    override fun getSchemaFile(): VirtualFile? = JsonSchemaProviderFactory.getResourceFile(Provider::class.java, "/schemas/xcodegen-project.json")

    override fun getSchemaType(): SchemaType = SchemaType.embeddedSchema
  }

  internal companion object {
    // project.yml is a common name: XcodeGen's has targets (or includes them) at the top level.
    private val TOP_LEVEL = Regex("""(?m)^(targets|include)\s*:""")
    private const val HEAD = 65536

    fun isXcodeGenSpec(file: VirtualFile): Boolean {
      if (file.isDirectory || file.name != "project.yml" && file.name != "project.yaml") return false
      // An open editor has the text being typed; the file on disk may not have the key yet.
      val text = FileDocumentManager.getInstance().getCachedDocument(file)?.charsSequence
        ?: runCatching { VfsUtilCore.loadText(file, HEAD) }.getOrNull() ?: return false
      return TOP_LEVEL.containsMatchIn(text)
    }
  }
}
