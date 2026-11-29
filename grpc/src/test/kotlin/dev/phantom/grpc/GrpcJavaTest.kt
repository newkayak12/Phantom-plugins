// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.grpc

import com.intellij.codeInsight.daemon.RelatedItemLineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.openapi.vfs.newvfs.NewVirtualFile
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiMethod
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

class GrpcJavaTest : LightJavaCodeInsightFixtureTestCase() {
  private val proto = """
    syntax = "proto3";
    package shop.v1;
    option java_package = "com.shop";
    message Req {}
    service Items {
      rpc GetItem(Req) returns (Req);
    }
  """.trimIndent()

  private val stub =
    "package com.shop; public final class ItemsGrpc { public static abstract class ItemsImplBase { public void getItem(Object r, Object o) {} } }"

  private fun gutterTargets(fileName: String, text: String, caretAt: String): List<String> {
    myFixture.configureByText(fileName, text)
    myFixture.editor.caretModel.moveToOffset(text.indexOf(caretAt) + 1)
    val gutter = myFixture.findGuttersAtCaret().single { it.tooltipText?.contains("Go to") == true }
    val info = (gutter as LineMarkerInfo.LineMarkerGutterIconRenderer<*>).lineMarkerInfo as RelatedItemLineMarkerInfo<*>
    return info.createGotoRelatedItems().mapNotNull {
      when (val e = it.element) {
        is PsiMethod -> e.containingClass?.name + "." + e.name
        is PsiClass -> e.name
        is ProtoNamedElement -> e.name
        else -> null
      }
    }.sorted()
  }

  private fun addGenerated() {
    myFixture.addClass(stub)
    myFixture.addClass(
      "package com.shop.impl; public class ItemsService extends com.shop.ItemsGrpc.ItemsImplBase { public void getItem(Object r, Object o) {} }",
    )
  }

  fun testRpcGutterListsStubAndImplementation() {
    addGenerated()
    assertEquals(listOf("ItemsImplBase.getItem", "ItemsService.getItem"), gutterTargets("items.proto", proto, "GetItem"))
  }

  fun testServiceGutterListsStubClassAndImplementation() {
    addGenerated()
    assertEquals(listOf("ItemsGrpc", "ItemsService"), gutterTargets("items.proto", proto, "Items {"))
  }

  fun testImplementationGuttersPointToTheProto() {
    myFixture.addClass(stub)
    myFixture.addFileToProject("items.proto", proto)
    val java = "package com.shop.impl; public class ItemsService extends com.shop.ItemsGrpc.ItemsImplBase {\n" +
      "  public void getItem(Object r, Object o) {}\n}"
    assertEquals(listOf("Items"), gutterTargets("ItemsService.java", java, "ItemsService extends"))
    assertEquals(listOf("GetItem"), gutterTargets("ItemsService.java", java, "getItem("))
  }

  fun testWithoutGeneratedCodeThereIsNoGutter() {
    myFixture.configureByText("items.proto", proto)
    myFixture.editor.caretModel.moveToOffset(proto.indexOf("GetItem") + 1)
    assertEmpty(myFixture.findGuttersAtCaret())
  }

  fun testGeneratedCodeOlderThanTheProtoIsStale() {
    val generated = myFixture.addClass("package com.shop; public final class ItemsGrpc {}").containingFile.virtualFile as NewVirtualFile
    val file = myFixture.configureByText("items.proto", proto) as ProtoFile
    val protoStamp = file.virtualFile.timeStamp
    generated.setTimeStamp(protoStamp + 1000)
    assertEmpty(GrpcJava.staleGeneratedFiles(file))
    generated.setTimeStamp(protoStamp - 1000)
    assertEquals(listOf("ItemsGrpc.java"), GrpcJava.staleGeneratedFiles(file).map { it.name })
  }
}