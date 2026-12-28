// Drives a sandbox IDE for the tabs and workspaces plugins (see their runIdeProbe task); not published, not in CI.
plugins {
  id("phantom-plugin")
}

version = "0.0.1"

// The lsi scenario looks up classes (PsiShortNamesCache), which the Java plugin provides.
// Since Phantom 262.261126 Java is the plugin Support for Java (dev.phantom.java, alias com.intellij.java), installed
// into the user's plugin directory instead of bundled; against such a Phantom the probe takes the installed copy.
val phantomJavaPlugin: String? = providers.gradleProperty("phantomJavaPlugin")
  .orElse(System.getProperty("user.home") + "/Library/Application Support/Phantom/PhantomIDEA/plugins/java").get()
  .takeIf { !providers.gradleProperty("platformFromRepository").isPresent && !file(providers.gradleProperty("phantomIde").get() + "/Contents/plugins/java").isDirectory && file(it).isDirectory }

dependencies {
  intellijPlatform {
    if (phantomJavaPlugin != null) localPlugin(phantomJavaPlugin) else bundledPlugin("com.intellij.java")
  }
}
