// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.exec

import com.intellij.openapi.Disposable
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import dev.phantom.db.core.PhantomDbBundle
import java.net.URLClassLoader
import java.nio.file.Path
import java.sql.Driver
import java.util.ServiceLoader
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Driver class loaders shared by all open projects, one per jar list, so two projects using the same server driver load
 * it once. A loader lives while a connection made through it is open ([acquire] until [Lease.release]) and closes with
 * the last one; the next connection loads the driver again.
 */
@Service(Service.Level.APP)
internal class DbDriverLoaders : Disposable {
  private class Entry(val loader: URLClassLoader) {
    var users = 0
    val drivers = HashMap<String, Driver>()
  }

  /** The driver a connection is made with; [release] once that connection is closed. */
  class Lease internal constructor(val driver: Driver, private val onRelease: () -> Unit) {
    private val released = AtomicBoolean()

    fun release() {
      if (released.compareAndSet(false, true)) onRelease()
    }
  }

  private val entries = HashMap<List<Path>, Entry>()

  @Synchronized
  fun acquire(jars: List<Path>, driverClass: String): Lease {
    val entry = entries.getOrPut(jars) { Entry(URLClassLoader(jars.map { it.toUri().toURL() }.toTypedArray(), ClassLoader.getPlatformClassLoader())) }
    try {
      val driver = entry.drivers.getOrPut(driverClass) { load(entry.loader, jars, driverClass) }
      entry.users++
      return Lease(driver) { release(jars, entry) }
    }
    catch (e: Throwable) {
      if (entry.users == 0) {
        entries.remove(jars)
        close(entry.loader)
      }
      throw e
    }
  }

  @Synchronized
  private fun release(jars: List<Path>, entry: Entry) {
    entry.users--
    if (entry.users == 0 && entries[jars] === entry) {
      entries.remove(jars)
      close(entry.loader)
    }
  }

  /** Whether a loader for [jars] is open. */
  @Synchronized
  fun isLoaded(jars: List<Path>): Boolean = jars in entries

  private fun load(loader: URLClassLoader, jars: List<Path>, driverClass: String): Driver = withContextClassLoader(loader) {
    try {
      Class.forName(driverClass, true, loader).getDeclaredConstructor().newInstance() as Driver
    }
    catch (_: ClassNotFoundException) {
      // older or repackaged drivers: use whatever the jar declares in META-INF/services
      ServiceLoader.load(Driver::class.java, loader).firstOrNull { it.javaClass.classLoader == loader }
      ?: throw DbException(PhantomDbBundle.message("db.driver.no.class", driverClass, jars.joinToString()))
    }
  }

  private fun close(loader: URLClassLoader) {
    // MySQL Connector/J keeps a cleanup thread per loader; stop it so the loader can go
    runCatching { loader.loadClass("com.mysql.cj.jdbc.AbandonedConnectionCleanupThread").getMethod("checkedShutdown").invoke(null) }
    runCatching { loader.close() }
  }

  @Synchronized
  override fun dispose() {
    entries.values.forEach { close(it.loader) }
    entries.clear()
  }

  companion object {
    /**
     * Whether a connection to [url] may use a shared loader: not for in-memory or embedded databases (H2 without
     * `tcp:`/`ssl:`, HSQLDB `mem:`/`file:`/`res:`, Derby without `//`, SQLite, any `:memory:`), whose data lives in the
     * driver's static state, so another project would see it and closing the last session would drop it.
     */
    fun sharesDriver(url: String): Boolean {
      val u = url.lowercase()
      return when {
        ":memory:" in u -> false
        u.startsWith("jdbc:h2:") -> u.removePrefix("jdbc:h2:").let { it.startsWith("tcp:") || it.startsWith("ssl:") }
        u.startsWith("jdbc:hsqldb:") -> u.removePrefix("jdbc:hsqldb:").let { r -> EMBEDDED_HSQLDB.none { r.startsWith(it) } }
        u.startsWith("jdbc:derby:") -> u.removePrefix("jdbc:derby:").startsWith("//")
        u.startsWith("jdbc:sqlite:") -> false
        else -> true
      }
    }

    private val EMBEDDED_HSQLDB = listOf("mem:", "file:", "res:")

    fun getInstance(): DbDriverLoaders = service()
  }
}
