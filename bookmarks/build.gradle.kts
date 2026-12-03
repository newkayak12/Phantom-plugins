plugins {
  id("phantom-plugin")
}

version = "0.1.0"

dependencies {
  intellijPlatform {
    // The Bookmarks Manager plugin implements BookmarksManager; the API interfaces live in the platform
    bundledPlugin("intellij.bookmarks.plugin")
    bundledModule("intellij.libraries.kotlinx.serialization.json")
  }
}
