// Drives a sandbox IDE for the tabs and workspaces plugins (see their runIdeProbe task); not published, not in CI.
plugins {
  id("phantom-plugin")
}

version = "0.0.1"

// The lsi scenario looks up classes (PsiShortNamesCache), which the Java plugin provides.

dependencies {
  intellijPlatform {
    phantomPlugin(project, "com.intellij.java")
  }
}
