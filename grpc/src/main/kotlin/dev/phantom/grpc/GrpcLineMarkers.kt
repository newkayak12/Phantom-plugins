// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.grpc

import com.intellij.codeInsight.daemon.RelatedItemLineMarkerInfo
import com.intellij.codeInsight.daemon.RelatedItemLineMarkerProvider
import com.intellij.codeInsight.navigation.NavigationGutterIconBuilder
import com.intellij.icons.AllIcons
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiIdentifier
import com.intellij.psi.PsiMethod

/** Gutter on a .proto service or rpc name: go to the generated stub and the implementing classes. */
class ProtoGrpcLineMarkerProvider : RelatedItemLineMarkerProvider() {
  override fun collectNavigationMarkers(element: PsiElement, result: MutableCollection<in RelatedItemLineMarkerInfo<*>>) {
    val named = GrpcJava.nameOf(element) ?: return
    val targets: List<PsiElement> = if (named.node.elementType == ProtoElements.SERVICE) {
      GrpcJava.stubClasses(named) + GrpcJava.implementations(named)
    } else {
      GrpcJava.rpcTargets(named)
    }
    if (targets.isEmpty()) return
    result += NavigationGutterIconBuilder.create(AllIcons.Gutter.ImplementedMethod)
      .setTargets(targets)
      .setTooltipText(GrpcBundle.message("gutter.proto.to.java"))
      .createLineMarkerInfo(element)
  }
}

/** Gutter on a Java gRPC service implementation and its rpc methods: go to the .proto declaration. */
class JavaGrpcLineMarkerProvider : RelatedItemLineMarkerProvider() {
  override fun collectNavigationMarkers(element: PsiElement, result: MutableCollection<in RelatedItemLineMarkerInfo<*>>) {
    if (element !is PsiIdentifier) return
    val target = when (val parent = element.parent) {
      is PsiClass -> if (parent.nameIdentifier == element) GrpcJava.implBaseOf(parent)?.let { GrpcJava.serviceFor(it) } else null
      is PsiMethod -> if (parent.nameIdentifier == element) GrpcJava.rpcFor(parent) else null
      else -> null
    } ?: return
    result += NavigationGutterIconBuilder.create(AllIcons.Gutter.ImplementingMethod)
      .setTargets(target)
      .setTooltipText(GrpcBundle.message("gutter.java.to.proto"))
      .createLineMarkerInfo(element)
  }
}
