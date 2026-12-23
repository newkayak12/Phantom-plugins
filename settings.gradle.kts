import org.jetbrains.intellij.platform.gradle.extensions.intellijPlatform

rootProject.name = "phantom-plugins"

pluginManagement {
  repositories {
    gradlePluginPortal()
    mavenCentral()
  }
}

plugins {
  id("org.jetbrains.intellij.platform.settings") version "2.20.1"
}

dependencyResolutionManagement {
  repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
  repositories {
    mavenCentral()
    intellijPlatform {
      defaultRepositories()
    }
  }
}

// One folder per plugin; each is listed in .phantom/marketplace.json
include("db")
include("lsp4ij")
include("spring")
include("spring-boot")
include("spring-security")
include("jpa")
include("reactive-streams")
include("ktor")
include("kubernetes")
include("profiler")
include("docker")
include("redis")
include("kafka")
include("swift")
include("validation")
include("migrations")
include("openapi")
include("http-client")
include("grpc")
include("terraform")
include("version-catalog")
include("local-insights")
include("string-helpers")
include("bookmarks")
include("tabs")
include("workspaces")
include("icons")
include("ai-integrations")
include("ai-visualization")
include("atlassian")
include("datadog")
include("strings")
include("rainbow")
include("ignore")
include("bytecode")
include("webp")
include("office-viewer")
include("modal-commit")
include("toml")
include("yaml")
include("sh")
include("lombok")
include("decompiler")
include("coverage")
include("textmate")
include("markdown")
include("cpu")
include("mybatis")
include("logs")
include("querydsl")
include("spring-cloud")
include("asyncapi")
include("testcontainers")
include("mermaid")
include("github")
include("editorconfig")
include("copyright")
include("htmltools")
include("testng")
include("java-i18n")
include("terminal")
include("git")
include("grammar")
include("properties")
include("junit")
include("repository-search")
include("json")
include("json-tools")
include("gradle-dsl")
include("groovy-scripting")
include("groovy")
include("groovy-live-templates")
include("images")
include("navbar")
include("recentfiles")
include("serviceview")
include("gradle-core")
include("gradle-java")
// Not compiled here: packages the Java plugin Phantom publishes to newkayak12/phantom-libs (see java/build.gradle.kts)
include("java")

// Not plugins: Kotlin compiler plugins some plugins compile with
include(":compiler-plugins:fleet-rpc")
include("grid")
include("endpoints")
include("local-shared-index")
include("sync")
include("theme")
include("graphql")
include("minimap")
include("android")
include("rust")

// Real-IDE probe (see realide-probe/): only with -PrealIde, never part of CI or the marketplace
if (providers.gradleProperty("realIde").isPresent) {
  include("realide-probe")
}
