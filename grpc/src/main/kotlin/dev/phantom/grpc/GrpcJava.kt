// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.grpc

import com.intellij.openapi.vfs.JarFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiManager
import com.intellij.psi.PsiMethod
import com.intellij.psi.search.FileTypeIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.ClassInheritorsSearch

/**
 * Finds the classes protoc-gen-grpc-java (`<Service>Grpc`) and protoc-gen-grpc-kotlin (`<Service>GrpcKt`) generate for a
 * service, and the classes extending their `ImplBase`. Names follow the generators: rpc `GetItem` becomes `getItem`.
 */
object GrpcJava {
  private val JAVA_PACKAGE = Regex("option\\s+java_package\\s*=\\s*\"([^\"]*)\"")

  fun javaPackage(file: ProtoFile): String = JAVA_PACKAGE.find(file.text)?.groupValues?.get(1) ?: file.packageName

  fun methodName(rpc: String): String = rpc.replaceFirstChar { it.lowercaseChar() }

  fun stubClasses(service: ProtoNamedElement): List<PsiClass> {
    val name = service.name ?: return emptyList()
    val file = service.containingFile as? ProtoFile ?: return emptyList()
    val pkg = javaPackage(file).let { if (it.isEmpty()) "" else "$it." }
    val facade = JavaPsiFacade.getInstance(service.project)
    val scope = GlobalSearchScope.allScope(service.project)
    return listOf("${name}Grpc", "${name}GrpcKt").mapNotNull { facade.findClass(pkg + it, scope) }
  }

  /** The generated base classes a server implementation extends. */
  fun implBases(service: ProtoNamedElement): List<PsiClass> {
    val name = service.name ?: return emptyList()
    return stubClasses(service).flatMap { stub ->
      listOfNotNull(stub.findInnerClassByName("${name}ImplBase", false), stub.findInnerClassByName("${name}CoroutineImplBase", false))
    }
  }

  fun implementations(service: ProtoNamedElement): List<PsiClass> {
    val scope = GlobalSearchScope.projectScope(service.project)
    return implBases(service).flatMap { ClassInheritorsSearch.search(it, scope, true).findAll() }.distinct()
  }

  /** Generated stub methods and implementing methods for an rpc. */
  fun rpcTargets(rpc: ProtoNamedElement): List<PsiMethod> {
    val service = rpc.parent as? ProtoNamedElement ?: return emptyList()
    val name = methodName(rpc.name ?: return emptyList())
    val bases = implBases(service).flatMap { it.findMethodsByName(name, false).asList() }
    val impls = implementations(service).flatMap { it.findMethodsByName(name, false).asList() }
    return bases + impls
  }

  /** The proto service a generated `ImplBase` belongs to. */
  fun serviceFor(base: PsiClass): ProtoNamedElement? {
    val baseName = base.name ?: return null
    val serviceName = baseName.removeSuffix("ImplBase").removeSuffix("Coroutine")
    val stub = base.containingClass ?: return null
    if (baseName == serviceName || stub.name != "${serviceName}Grpc" && stub.name != "${serviceName}GrpcKt") return null
    val pkg = stub.qualifiedName?.substringBeforeLast('.', "").orEmpty()
    val project = base.project
    val psiManager = PsiManager.getInstance(project)
    for (vf in FileTypeIndex.getFiles(ProtoFileType.INSTANCE, GlobalSearchScope.allScope(project))) {
      val file = psiManager.findFile(vf) as? ProtoFile ?: continue
      if (javaPackage(file) != pkg) continue
      file.definitions.firstOrNull { it.node.elementType == ProtoElements.SERVICE && it.name == serviceName }?.let { return it }
    }
    return null
  }

  /** The generated `ImplBase` a class extends directly or indirectly, if any. */
  fun implBaseOf(cls: PsiClass): PsiClass? {
    var current = cls.superClass
    while (current != null) {
      if (current.name?.endsWith("ImplBase") == true && current.containingClass?.name?.contains("Grpc") == true) return current
      current = current.superClass
    }
    return null
  }

  fun rpcFor(method: PsiMethod): ProtoNamedElement? {
    val cls = method.containingClass ?: return null
    val base = implBaseOf(cls) ?: return null
    val service = serviceFor(base) ?: return null
    return service.members.firstOrNull { it.node.elementType == ProtoElements.RPC && methodName(it.name.orEmpty()) == method.name }
  }

  /** Generated source files (not library jars) whose modification time is older than [proto]. */
  fun staleGeneratedFiles(proto: ProtoFile): List<VirtualFile> {
    val protoStamp = proto.virtualFile?.timeStamp ?: return emptyList()
    return proto.definitions.filter { it.node.elementType == ProtoElements.SERVICE }
      .flatMap { stubClasses(it) }
      .mapNotNull { it.navigationElement.containingFile?.virtualFile }
      .filter { it.fileSystem !is JarFileSystem && it.timeStamp < protoStamp }
      .distinct()
  }

  /** The service or rpc whose name identifier is [element]. */
  fun nameOf(element: PsiElement): ProtoNamedElement? =
    (element.parent as? ProtoNamedElement)?.takeIf { it.nameIdentifier == element }
      ?.takeIf { it.node.elementType == ProtoElements.SERVICE || it.node.elementType == ProtoElements.RPC }
}
