plugins {
  id("phantom-plugin")
}

version = "0.3.2"

dependencies {
  intellijPlatform {
    // the page tab renders Confluence pages with JCEF
    bundledModule("intellij.platform.ui.jcef")
    bundledModule("intellij.libraries.jcef")
  }
}
