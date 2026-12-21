// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.db.core.DbDataSource
import dev.phantom.db.core.DbDrivers
import dev.phantom.db.core.Dbms
import dev.phantom.db.core.exec.DbConnectionService
import dev.phantom.db.core.exec.DbDriverLoaders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.net.URLClassLoader
import java.nio.file.Path

class DbDriverLoadersTest : BasePlatformTestCase() {
  companion object {
    init {
      System.setProperty("idea.load.plugins.id", "dev.phantom.db,org.jetbrains.kotlin")
    }
  }

  private fun h2(url: String) = DbDataSource().apply { name = "l"; dbms = Dbms.H2; driverId = "h2"; user = "sa"; this.url = url }

  private fun h2Jars(): List<Path> = DbDrivers.find(project, h2("jdbc:h2:mem:x"))!!.jars

  /** Two connection services stand for the services of two projects. */
  private fun withTwoProjects(block: (DbConnectionService, DbConnectionService) -> Unit) {
    val scope = CoroutineScope(SupervisorJob())
    val a = DbConnectionService(project, scope)
    val b = DbConnectionService(project, scope)
    try {
      block(a, b)
    }
    finally {
      a.dispose()
      b.dispose()
      scope.cancel()
    }
  }

  /** The class loader of the console connection [service] opens for [ds]. */
  private fun loaderOf(service: DbConnectionService, ds: DbDataSource): ClassLoader = runBlocking {
    service.withConnection(ds, DbConnectionService.Purpose.CONSOLE) { it.javaClass.classLoader }
  }

  /** An H2 server reached over TCP, started from the driver jars in a loader of its own. */
  private fun withH2Server(jars: List<Path>, block: (Int) -> Unit) {
    val loader = URLClassLoader(jars.map { it.toUri().toURL() }.toTypedArray(), ClassLoader.getPlatformClassLoader())
    val serverClass = loader.loadClass("org.h2.tools.Server")
    val server = serverClass.getMethod("createTcpServer", Array<String>::class.java).invoke(null, arrayOf("-tcpPort", "0", "-ifNotExists"))
    serverClass.getMethod("start").invoke(server)
    try {
      block(serverClass.getMethod("getPort").invoke(server) as Int)
    }
    finally {
      serverClass.getMethod("stop").invoke(server)
      loader.close()
    }
  }

  /** Both projects use one loader for a server URL; it closes once the last session using it has ended. */
  fun testServerUrlSharesOneLoaderUntilTheLastSessionEnds() {
    val jars = h2Jars()
    withH2Server(jars) { port ->
      val ds = h2("jdbc:h2:tcp://localhost:$port/mem:loaders_${System.nanoTime()}")
      withTwoProjects { a, b ->
        assertSame(loaderOf(a, ds), loaderOf(b, ds))
        a.dispose()
        assertTrue(DbDriverLoaders.getInstance().isLoaded(jars))
        b.dispose()
        assertFalse(DbDriverLoaders.getInstance().isLoaded(jars))
      }
    }
  }

  /** An in-memory database lives in the driver's classes, so each project keeps its own loader. */
  fun testInMemoryUrlKeepsALoaderPerProject() {
    val ds = h2("jdbc:h2:mem:loaders_${System.nanoTime()};DB_CLOSE_DELAY=-1")
    withTwoProjects { a, b ->
      assertNotSame(loaderOf(a, ds), loaderOf(b, ds))
      assertFalse(DbDriverLoaders.getInstance().isLoaded(h2Jars()))
    }
  }

  fun testEmbeddedUrlsAreNotShared() {
    for (url in listOf("jdbc:h2:mem:a", "jdbc:h2:file:/tmp/a", "jdbc:h2:~/a", "jdbc:hsqldb:mem:a", "jdbc:hsqldb:file:a", "jdbc:hsqldb:res:a",
                       "jdbc:derby:a;create=true", "jdbc:sqlite:a.db", "jdbc:duckdb::memory:")) {
      assertFalse(url, DbDriverLoaders.sharesDriver(url))
    }
    for (url in listOf("jdbc:h2:tcp://h/a", "jdbc:h2:ssl://h/a", "jdbc:hsqldb:hsql://h/a", "jdbc:derby://h/a", "jdbc:mysql://h/a",
                       "jdbc:postgresql://h/a")) {
      assertTrue(url, DbDriverLoaders.sharesDriver(url))
    }
  }

  /** Two users of the same jars share one driver, whose loader closes with the last of them. */
  fun testLoaderClosesWithLastLease() {
    val jars = h2Jars()
    val loaders = DbDriverLoaders()
    try {
      val a = loaders.acquire(jars, "org.h2.Driver")
      val b = loaders.acquire(jars, "org.h2.Driver")
      assertSame(a.driver, b.driver)
      a.release()
      a.release()
      assertTrue(loaders.isLoaded(jars))
      b.release()
      assertFalse(loaders.isLoaded(jars))
    }
    finally {
      loaders.dispose()
    }
  }
}
