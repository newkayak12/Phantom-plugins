plugins {
  id("phantom-plugin")
}

version = "0.3.6"

dependencies {
  intellijPlatform {
    // the page tab renders Confluence pages with JCEF
    bundledModule("intellij.platform.ui.jcef")
    bundledModule("intellij.libraries.jcef")
  }
}
