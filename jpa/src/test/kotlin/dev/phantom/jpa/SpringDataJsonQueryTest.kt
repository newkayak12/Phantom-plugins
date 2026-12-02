// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jpa

import com.intellij.json.json5.Json5Language
import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.psi.PsiLanguageInjectionHost
import com.intellij.psi.PsiLiteralExpression
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase
import dev.phantom.jpa.core.PhantomJpaBundle
import dev.phantom.jpa.json.SpringDataQueryFieldInspection

class SpringDataJsonQueryTest : LightJavaCodeInsightFixtureTestCase() {
  override fun getProjectDescriptor() = RealJdk

  override fun setUp() {
    super.setUp()
    myFixture.addClass("package org.springframework.data.repository; public interface Repository<T, ID> {}")
    myFixture.addClass("package org.springframework.data.annotation; public @interface Id {}")
    myFixture.addClass(
      "package org.springframework.data.mongodb.repository; public @interface Query { String value() default \"\"; String fields() default \"\"; String sort() default \"\"; }",
    )
    myFixture.addClass("package org.springframework.data.mongodb.core.mapping; public @interface Field { String value() default \"\"; String name() default \"\"; }")
    myFixture.addClass("package org.springframework.data.elasticsearch.annotations; public @interface Query { String value() default \"\"; }")
    myFixture.addClass("package demo; public class Address { String city; }")
    myFixture.addClass(
      """
      package demo;
      import org.springframework.data.annotation.Id;
      import org.springframework.data.mongodb.core.mapping.Field;
      public class Person {
        @Id String key;
        String name;
        @Field("yrs") int age;
        java.util.List<Address> addresses;
        java.util.Map<String, String> tags;
      }
      """.trimIndent(),
    )
    myFixture.enableInspections(SpringDataQueryFieldInspection())
  }

  fun testMongoQueryIsJson5WithPlaceholdersAsNumbers() {
    myFixture.configureByText(
      "PersonRepository.java",
      """
      package demo;
      import org.springframework.data.mongodb.repository.Query;
      interface PersonRepository extends org.springframework.data.repository.Repository<Person, String> {
        @Query("{ 'name': ?0, 'yrs': { ${'$'}gt: ?#{[1]} } }")
        java.util.List<Person> find(String name, int age);
      }
      """.trimIndent(),
    )
    val host = PsiTreeUtil.findChildrenOfType(myFixture.file, PsiLiteralExpression::class.java).single()
    val injected = InjectedLanguageManager.getInstance(project).getInjectedPsiFiles(host)!!.map { it.first }.distinct().single { it.language == Json5Language.INSTANCE }
    assertEquals("{ 'name': 0, 'yrs': { \$gt: 0 } }", injected.text)
    assertEquals(emptyList<String>(), unknownFields())
  }

  fun testUnknownMongoFieldsAreReported() {
    myFixture.configureByText(
      "PersonRepository.java",
      """
      package demo;
      import org.springframework.data.mongodb.repository.Query;
      interface PersonRepository extends org.springframework.data.repository.Repository<Person, String> {
        @Query(value = "{ '_id': ?0, 'addresses.city': 'x', 'tags.any': 1, ${'$'}or: [ { 'nmae': 1 }, { 'addresses.zip': 2 } ] }", fields = "{ 'age': 1 }")
        java.util.List<Person> find(String id);
      }
      """.trimIndent(),
    )
    assertEquals(listOf("nmae", "addresses.zip", "age"), unknownFields())
  }

  fun testElasticLeafQueryFields() {
    myFixture.configureByText(
      "PersonSearch.java",
      """
      package demo;
      import org.springframework.data.elasticsearch.annotations.Query;
      interface PersonSearch extends org.springframework.data.repository.Repository<Person, String> {
        @Query("{ \"bool\": { \"must\": [ { \"match\": { \"name.keyword\": \"?0\" } }, { \"term\": { \"nick\": \"?0\" } } ] } }")
        java.util.List<Person> find(String name);
      }
      """.trimIndent(),
    )
    assertEquals(listOf("nick"), unknownFields())
  }

  fun testKotlinRepositoryAndConstructorPropertyField() {
    myFixture.addFileToProject(
      "demo/Pet.kt",
      "package demo\n\nclass Pet(@org.springframework.data.mongodb.core.mapping.Field(\"nm\") val name: String)\n",
    )
    myFixture.configureByText(
      "PetRepository.kt",
      """
      package demo

      interface PetRepository : org.springframework.data.repository.Repository<Pet, String> {
          @org.springframework.data.mongodb.repository.Query("{ 'nm': ?0, 'name': 1 }")
          fun find(name: String): List<Pet>
      }
      """.trimIndent(),
    )
    assertEquals(listOf("name"), unknownFields())
  }

  fun testOtherAnnotationsAreNotInjected() {
    myFixture.configureByText("A.java", "class A { @SuppressWarnings(\"{ 'a': 1 }\") void f() {} }")
    val host = PsiTreeUtil.findChildrenOfType(myFixture.file, PsiLanguageInjectionHost::class.java).single()
    assertNull(InjectedLanguageManager.getInstance(project).getInjectedPsiFiles(host))
  }

  private fun unknownFields(): List<String> {
    val prefix = PhantomJpaBundle.message("spring.data.query.unknown.field", "#", "#").substringBefore("'#'")
    return myFixture.doHighlighting().mapNotNull { it.description }.filter { it.startsWith(prefix) }.map { it.substringAfter("'").substringBefore("'") }
  }
}
