import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  id("phantom-plugin")
}

version = "0.2.5"

// Whether the IDE the plugin builds against still bundles the Kotlin plugin (IntelliJ Community from the repository does)
val kotlinBundled = providers.gradleProperty("platformFromRepository").isPresent ||
  project.name in providers.gradleProperty("platformFromRepositoryFor").orNull.orEmpty().split(',').map { it.trim() } ||
  file("${providers.gradleProperty("phantomIde").get()}/Contents/plugins/Kotlin").isDirectory

// Uses @Internal indexing API, so an installed zip must not load on another Phantom build than the one it is tested against
intellijPlatform {
  pluginConfiguration {
    ideaVersion {
      sinceBuild = "262.261116"
      untilBuild = "262.*"
    }
  }
}

dependencies {
  intellijPlatform {
    // CodeSmellDetector, the file analysis of the agent index queries
    bundledModule("intellij.platform.vcs.impl")
    testBundledPlugin("com.intellij.java")
    if (kotlinBundled) testBundledPlugin("org.jetbrains.kotlin")
    testFramework(TestFrameworkType.Plugin.Java, providers.gradleProperty("platformTestBuild"))
  }
}

tasks.named<Test>("test") {
  // Stubs reuse is off by default (registry key phantom.localsharedindex.stubs); the tests cover it switched on.
  systemProperty("phantom.localsharedindex.stubs", "true")
  if (!kotlinBundled) {
    filter {
      excludeTestsMatching("dev.phantom.localsharedindex.LocalSharedIndexAllowlistKotlinTest")
      excludeTestsMatching("dev.phantom.localsharedindex.LocalSharedIndexStubsKotlinTest")
      excludeTestsMatching("dev.phantom.localsharedindex.LocalSharedIndexKotlinTest")
      excludeTestsMatching("dev.phantom.localsharedindex.LocalSharedIndexAliasKotlinTest")
    }
  }
}

// Real-IDE probe: ./gradlew -PrealIde -PplatformFromRepository=true --no-configuration-cache :local-shared-index:runIdeProbe
// [-PprobeOut=dir]; not part of CI or the zip. Reports: build/realide/lsi/{first,second}/report.json.
// It opens checkout "first" of a generated Java project (indexing it and filling the cache), then a clone of it, "second",
// in the same sandbox, and runs the lsi scenario in each; the second run checks that lookups answer from aliased data.
// The installed Phantom bundles no Java plugin, so the run needs the IntelliJ Community platform (-PplatformFromRepository).
if (providers.gradleProperty("realIde").isPresent) {
  val probeOut = providers.gradleProperty("probeOut").orElse(layout.buildDirectory.dir("realide/lsi").map { it.asFile.absolutePath })
  val fixtures = layout.buildDirectory.dir("realide-fixtures")
  val probeDependency = project.dependencies.project(":realide-probe")
  val checkouts = listOf("first", "second")
  val probeClasses = 300

  val probeFixtures = tasks.register("probeFixtures") {
    doLast {
      val root = fixtures.get().asFile
      root.deleteRecursively()
      val first = root.resolve("first")
      first.resolve(".idea").mkdirs()
      first.resolve(".idea/modules.xml").writeText(
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<project version=\"4\"><component name=\"ProjectModuleManager\"><modules>" +
          "<module fileurl=\"file://\$PROJECT_DIR\$/probe.iml\" filepath=\"\$PROJECT_DIR\$/probe.iml\" /></modules></component></project>\n",
      )
      first.resolve("probe.iml").writeText(
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<module type=\"JAVA_MODULE\" version=\"4\"><component name=\"NewModuleRootManager\">" +
          "<content url=\"file://\$MODULE_DIR\$\"><sourceFolder url=\"file://\$MODULE_DIR\$/src\" isTestSource=\"false\" /></content>" +
          "<orderEntry type=\"sourceFolder\" forTests=\"false\" /></component></module>\n",
      )
      val src = first.resolve("src/probe").apply { mkdirs() }
      for (i in 0 until probeClasses) {
        src.resolve("Probe$i.java").writeText("package probe;\n\npublic class Probe$i {\n  int probeword$i() { return $i; }\n}\n")
      }
      // A clone, not a copy: the local shared index matches files clean in git by their blob id
      fun git(dir: File, vararg args: String) {
        val p = ProcessBuilder("git", *args).directory(dir).redirectErrorStream(true).start()
        val output = p.inputStream.bufferedReader().readText()
        check(p.waitFor() == 0) { "git ${args.joinToString(" ")}: $output" }
      }
      git(first, "init", "-q")
      git(first, "add", ".")
      git(first, "-c", "user.name=probe", "-c", "user.email=probe@localhost", "commit", "-q", "-m", "probe")
      git(root, "clone", "-q", first.absolutePath, "second")
    }
  }

  intellijPlatformTesting {
    val runs = checkouts.map { checkout ->
      runIde.register("runIdeProbe" + checkout.replaceFirstChar { it.uppercase() }) {
        // One sandbox (same suffix) for both runs: the second checkout borrows what the first one indexed into its system
        // directory, which a per-task sandbox would not share.
        sandboxDirectory = layout.buildDirectory.dir("realide-sandbox")
        prepareSandboxTask { sandboxSuffix = "_lsiProbe" }
        plugins {
          localPlugin(probeDependency)
        }
        task {
          dependsOn(probeFixtures)
          val out = probeOut.get() + "/" + checkout
          val project = fixtures.get().asFile.resolve(checkout).absolutePath
          doFirst { File(out).mkdirs() }
          jvmArgs(
            "-Dphantom.probe.scenario=lsi",
            "-Dphantom.probe.out=$out",
            "-Dphantom.probe.plugin=dev.phantom.local-shared-index",
            "-Dphantom.probe.watchdog.ms=600000",
            "-Dphantom.probe.lsi.quiet.ms=10000",
            "-Dphantom.probe.lsi.classes=Probe0,Probe${probeClasses - 1}",
            "-Dphantom.probe.lsi.words=probeword0",
            "-Dphantom.localsharedindex.stubs=true",
            "-Dphantom.probe.lsi.aliased=${checkout == "second"}",
            // The plugin's since-build is a Phantom build; IntelliJ Community 262 numbers its builds lower
            "-Didea.ignore.plugin.compatibility=true",
            "-Didea.trust.all.projects=true",
            "-Dide.trust.all.projects=true",
            "-Djb.consents.confirmation.enabled=false",
            "-Djb.privacy.policy.text=<!--999.999-->",
            "-Dide.show.tips.on.startup.default.value=false",
            "-Dide.no.platform.update=true",
            "-Dnosplash=true",
          )
          args(project)
        }
      }
    }
    runs[1].configure { task { dependsOn(runs[0]) } }
  }
  tasks.register("runIdeProbe") { dependsOn("runIdeProbeSecond") }
}
