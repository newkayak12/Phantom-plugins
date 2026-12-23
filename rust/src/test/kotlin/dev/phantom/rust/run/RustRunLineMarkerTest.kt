// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class RustRunLineMarkerTest : BasePlatformTestCase() {
  private fun open(path: String, text: String) = myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject(path, text).virtualFile)

  private fun markedNames(): List<String> {
    val contributor = RustRunLineMarkerContributor()
    return PsiTreeUtil.collectElements(myFixture.file) { it.firstChild == null && contributor.getInfo(it) != null }.map { it.text }
  }

  private fun configurationAt(text: String): CargoRunConfiguration {
    val element = myFixture.file.findElementAt(myFixture.file.text.indexOf(text))!!
    return ConfigurationContext(element).configuration!!.configuration as CargoRunConfiguration
  }

  override fun setUp() {
    super.setUp()
    myFixture.addFileToProject("app/Cargo.toml", "[package]\nname = \"hello-app\"\nversion = \"0.1.0\"\n")
  }

  fun testMainOfSrcMainRunsThePackageBinary() {
    open("app/src/main.rs", "// entry\nfn helper() {}\nfn main() { helper(); }\n")
    assertEquals(listOf("main"), markedNames())
    val configuration = configurationAt("main()")
    assertEquals(CargoCommand.RUN, configuration.options.command)
    assertEquals("hello-app", configuration.options.bin)
    assertTrue(configuration.options.directory!!.endsWith("/app"))
  }

  fun testMainOfSrcBinRunsThatBinary() {
    open("app/src/bin/tool.rs", "fn main() {}\n")
    assertEquals("tool", configurationAt("main").options.bin)
    open("app/src/bin/server/main.rs", "fn main() {}\n")
    assertEquals("server", configurationAt("main").options.bin)
  }

  fun testTestsAndTestModulesFilterByPath() {
    open(
      "app/src/net/client.rs",
      """
      pub fn connect() {}

      #[cfg(test)]
      mod tests {
          use super::*;

          #[test]
          fn connects() {}

          #[tokio::test(flavor = "multi_thread")]
          pub(crate) async fn connects_async() {}

          #[test_case(1)]
          fn not_a_test(x: i32) {}

          mod inner {
              #[test]
              #[should_panic]
              fn panics() {}
          }
      }
      """.trimIndent(),
    )
    assertEquals(listOf("tests", "connects", "connects_async", "panics"), markedNames())
    val configuration = configurationAt("connects()")
    assertEquals(CargoCommand.TEST, configuration.options.command)
    assertEquals("net::client::tests::connects", configuration.options.testFilter)
    assertEquals("net::client::tests::inner::panics", configurationAt("panics").options.testFilter)
    assertEquals("net::client::tests", configurationAt("tests {").options.testFilter)
  }

  fun testIntegrationTestHasNoModulePrefix() {
    open("app/tests/api.rs", "#[test]\nfn works() {}\n")
    assertEquals("works", configurationAt("works").options.testFilter)
  }

  // Outside a Cargo package, and fn main in a library file, have nothing to run
  fun testNoIconsOutsideTargets() {
    open("app/src/lib.rs", "fn main() {}\nmod util;\n")
    assertEmpty(markedNames())
    open("loose/main.rs", "fn main() {}\n#[test]\nfn t() {}\n")
    assertEmpty(markedNames())
  }
}
