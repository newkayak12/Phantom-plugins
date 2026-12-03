// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.localsharedindex

import com.intellij.ide.plugins.PluginManager
import com.intellij.openapi.diagnostic.ControlFlowException
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.util.registry.Registry
import com.intellij.openapi.vfs.VirtualFileWithId
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubUpdatingIndexStorage
import com.intellij.util.indexing.FileBasedIndexExtension
import com.intellij.util.indexing.FileBasedIndexInfrastructureExtensionUpdatableIndex
import com.intellij.util.indexing.FileContent
import com.intellij.util.indexing.FileContentImpl
import com.intellij.util.indexing.IdFilter
import com.intellij.util.indexing.IndexInfrastructureExtensionUpdate
import com.intellij.util.indexing.IndexExtension
import com.intellij.util.indexing.IndexedFile
import com.intellij.util.indexing.IndexingDataKeys
import com.intellij.util.indexing.IndexedHashesSupport
import com.intellij.util.indexing.StorageUpdate
import com.intellij.util.indexing.UpdatableIndex
import com.intellij.util.indexing.ValueContainer
import com.intellij.util.indexing.impl.InputData
import com.intellij.util.indexing.impl.ValueContainerProcessor
import com.intellij.openapi.vfs.newvfs.persistent.PersistentFS
import com.intellij.util.indexing.FileBasedIndex
import com.intellij.util.indexing.impl.MapReduceIndex
import com.intellij.util.indexing.impl.MapReduceIndexMappingException
import com.intellij.util.Processor
import dev.phantom.localsharedindex.store.LocalSharedIndexStore
import dev.phantom.localsharedindex.store.StoreHeader
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Serves the key-value map of a file from the store when another checkout already indexed the same bytes, and
 * records the maps this checkout computes. Everything else, including removals and unsaved document text, goes to
 * [base] untouched.
 */
internal class CachingIndex<K, V, D>(
  private val base: UpdatableIndex<K, V, FileContent, D>,
  private val indexName: String,
  private val codec: EntryCodec<K, V>,
  private val store: LocalSharedIndexStore,
  private val stubs: Boolean,
  private val header: StoreHeader,
) : FileBasedIndexInfrastructureExtensionUpdatableIndex<K, V, FileContent, D>,
    UpdatableIndex<K, V, FileContent, D> by base {

  // Set when a verified hit differed from a fresh computation; the index then runs without the cache until restart.
  private val disabled = AtomicBoolean()

  // Resolved once: a service lookup per file per index is overhead stock indexing does not have.
  private val stats = LocalSharedIndexStatistics.getInstance()

  // Files skipped during scanning because a donor with the same content was indexed (LocalSharedIndexStatusProcessor).
  private val aliases: IndexAliases? = if (LocalSharedIndexAllowlist.aliasable(indexName)) AliasRegistry.of(indexName) else null

  // A platform clear (rebuild, repaired stub name storage, version change) makes everything cached for this index suspect.
  override fun clear() {
    try {
      base.clear()
    }
    finally {
      // A rebuild requested for lost aliases (LocalSharedIndexExtension.rebuildAliasedIndexes) leaves the cached maps valid.
      if (!rebuildsKeepingCache.remove(indexName)) {
        store.clear(indexName)
        store.ensureHeader(indexName, header) // the index lives on after a clear and keeps using the cache
      }
      AliasRegistry.clear(indexName)
    }
  }

  override fun <E : Exception> withData(key: K & Any, processor: ValueContainerProcessor<V, E>): Boolean =
    withAliasData(base, aliases, key, processor)

  // Only indexes whose key listing honors the IdFilter (KeyHashLog) need the keys borrowed through aliases.
  private val borrowedKeys: BorrowedKeys<K>? = aliases?.takeIf { base.extension.let { it is FileBasedIndexExtension && it.traceKeyHashToVirtualFileMapping() } }
    ?.let { BorrowedKeys(it) { donor -> base.getIndexedFileData(donor).keys } }

  // Keys only a donor has, of an alias the filter accepts (completion over the Kotlin name indexes).
  override fun processAllKeys(processor: Processor<in K>, scope: GlobalSearchScope, idFilter: IdFilter?): Boolean =
    processWithBorrowedKeys(borrowedKeys, idFilter, processor) { base.processAllKeys(processor, scope, idFilter) }

  override fun getIndexedFileData(fileId: Int): Map<K, V> = base.getIndexedFileData(aliases?.donorOf(fileId) ?: fileId)

  override fun getBaseIndex(): UpdatableIndex<K, V, FileContent, D> = base

  // Caches keyed on FileBasedIndex.getIndexModificationStamp must also see aliases that scanning added.
  override fun getModificationStamp(): Long = base.modificationStamp + (aliases?.modificationCount ?: 0)

  @Suppress("TooGenericExceptionCaught") // decoding a stale payload fails in any way, see the catch below
  override fun mapInputAndPrepareUpdate(inputId: Int, content: FileContent?): IndexInfrastructureExtensionUpdate {
    val repeated = stubs && isRebuildRequested(content)
    if (LocalSharedIndexAllowlist.aliases(indexName)) aliases?.let { aliases -> aliasOnUpdate(aliases, inputId, content, repeated)?.let { return it } }
    if (disabled.get() || content !is FileContentImpl || !isCacheable(content, stubs)) {
      return IndexInfrastructureExtensionUpdate(base.mapInputAndPrepareUpdate(inputId, content), false)
    }
    val epoch = store.epochOf(indexName) // before anything is mapped: a clear after this point drops the record
    val key = CacheKeys.keyFor(content, base.extension.indexer)
    if (repeated) {
      LOG.info("Phantom local shared index: reindex of ${content.file.path} requested; mapping it instead of the cached $indexName entry")
      store.remove(indexName, key) // moves the epoch: the fresh record is written under the new one
      stats.miss(content.project, indexName, content.file)
      return indexStubs(inputId, content, key, store.epochOf(indexName))
    }
    val stored = store.get(indexName, key)
    if (stored != null) {
      val data = try {
        codec.decode(stored.payload, inputId)
      }
      // A CRC-valid payload can still be stale for the current indexer, and then the externalizer fails in any way.
      catch (e: Exception) {
        rethrowCancellation(e)
        LOG.debug("Cannot decode the cached entry of $indexName, indexing the file", e)
        store.remove(indexName, key) // unreadable record: forget it and index the file
        null
      }
      if (data != null) {
        val recomputed = verify(content, data)
        if (recomputed == null) {
          stats.hit(content.project, indexName, content.file, stored.mapMicros)
          return IndexInfrastructureExtensionUpdate(prepareFromData(inputId, content, data), true)
        }
        LOG.error("Phantom local shared index: cached data of $indexName differs for ${content.file.path}; cache off for $indexName until restart")
        disabled.set(true)
        store.remove(indexName, key)
        stats.miss(content.project, indexName, content.file)
        return IndexInfrastructureExtensionUpdate(prepareFromData(inputId, content, recomputed), false)
      }
    }
    stats.miss(content.project, indexName, content.file)
    return if (stubs) indexStubs(inputId, content, key, epoch) else indexAndStore(inputId, content, key, epoch)
  }

  /**
   * A file reaches the indexer (VFS change events take this path, not scanning): it stops being an alias, and aliases
   * borrowing its old data are indexed on their own. When another file with the same content key is indexed, the file
   * becomes its alias and only its own old data is removed (no mapping, no writing of the new data); otherwise it
   * becomes the donor for its key and is indexed normally (null is returned).
   */
  private fun aliasOnUpdate(aliases: IndexAliases, inputId: Int, content: FileContent?, repeated: Boolean): IndexInfrastructureExtensionUpdate? {
    aliases.forgetFile(inputId)
    val orphans = aliases.dropDonor(inputId)
    if (orphans.isNotEmpty()) reindex(orphans)
    if (repeated) return null // the donor's stub tree did not match this file's text: it is indexed on its own
    // A file inside an archive (jar, jrt) has one id for every project using that library (PersistentFSImpl.findRoot
    // keys roots by path, not project): it is indexed once and never needs a stand-in, and as a donor it only grows the
    // saved list.
    if (content !is FileContentImpl || !isCacheable(content, stubs) || !content.file.isInLocalFileSystem) return null
    val key = CacheKeys.keyFor(content, base.extension.indexer)
    val donor = aliases.donorFor(key)?.takeIf { it != inputId && aliases.isLive(it) && aliases.aliasIfDonor(inputId, it, key) }
    if (donor == null) {
      aliases.recordDonor(key, inputId, content.file.length, content.fileName)
      GitBlobs.blobOf(content.file)?.let { blob ->
        aliases.recordBlobDonor(CacheKeys.blobKeyFor(content, blob, base.extension.indexer), inputId)
      }
      return null
    }
    val removal = base.mapInputAndPrepareUpdate(inputId, null)
      // The Stubs storage records the indexed length of a file only from content (StubUpdatingIndexStorage); the length
      // of the old content would make StubTreeLoaderImpl report the borrowed stub tree as outdated.
      .let { if (stubs) StubUpdatingIndexStorage.withStubIndexingDiagnosticUpdate(inputId, content, it) else it }
    stats.hit(content.project, indexName, content.file, 0)
    return IndexInfrastructureExtensionUpdate(removal, true)
  }

  private fun reindex(fileIds: Set<Int>) {
    val fs = PersistentFS.getInstance()
    for (id in fileIds) {
      base.setUnindexedStateForFile(id)
      fs.findFileById(id)?.let { FileBasedIndex.getInstance().requestReindex(it) }
    }
  }

  /** For every Nth hit ([VERIFY_KEY]) recomputes the map; returns it when it differs from [cached], else null. */
  @Suppress("TooGenericExceptionCaught") // a failing verification must never break indexing
  private fun verify(content: FileContentImpl, cached: Map<K, V>): Map<K, V>? {
    val every = Registry.intValue(VERIFY_KEY, 0)
    if (every <= 0 || verifiedHits.incrementAndGet() % every != 0L) return null
    return try {
      mapLikePlatform(base.extension, content).takeIf { it != cached }
    }
    catch (e: Exception) {
      rethrowCancellation(e)
      LOG.debug("Cannot verify the cached entry of $indexName", e)
      null
    }
  }

  private fun indexAndStore(inputId: Int, content: FileContentImpl, key: ByteArray, epoch: Int): IndexInfrastructureExtensionUpdate {
    val started = System.nanoTime()
    val update = base.mapInputAndPrepareUpdate(inputId, content)
    if (update is MapReduceIndex<*, *, *>.IndexStorageUpdate) {
      @Suppress("UNCHECKED_CAST")
      val data = update.inputData.keyValues as Map<K, V>
      store.put(indexName, key, microsSince(started), epoch) { codec.encode(data) }
    }
    return IndexInfrastructureExtensionUpdate(update, false)
  }

  // The stub storage returns an opaque update, so the map is computed here and the update is built from it.
  private fun indexStubs(inputId: Int, content: FileContentImpl, key: ByteArray, epoch: Int): IndexInfrastructureExtensionUpdate {
    val started = System.nanoTime()
    val data = mapLikePlatform(base.extension, content)
    val micros = microsSince(started)
    store.put(indexName, key, micros, epoch) { codec.encode(data) }
    return IndexInfrastructureExtensionUpdate(prepareFromData(inputId, content, data), false)
  }

  private fun prepareFromData(inputId: Int, content: FileContent, data: Map<K, V>): StorageUpdate {
    val update = base.prepareUpdate(inputId, InputData(data))
    return if (stubs) StubUpdatingIndexStorage.withStubIndexingDiagnosticUpdate(inputId, content, update) else update
  }

  // Java interface defaults: forwarded by hand so that the base index sees them, not the interface's empty body.
  override fun setIndexedStateForFileOnFileIndexMetaData(fileId: Int, fileIndexMetaData: D?, isProvidedByInfrastructureExtension: Boolean) =
    base.setIndexedStateForFileOnFileIndexMetaData(fileId, fileIndexMetaData, isProvidedByInfrastructureExtension)

  override fun setIndexedStateForFile(fileId: Int, file: IndexedFile, isProvidedByInfrastructureExtension: Boolean) =
    base.setIndexedStateForFile(fileId, file, isProvidedByInfrastructureExtension)

  override fun canUpdate(): Boolean = base.canUpdate()

  @Deprecated("Deprecated in the platform; answered through withData so that aliases are included")
  override fun getData(key: K & Any): ValueContainer<V> = copyOfData(this, key)
}

/**
 * The platform asked for this file to be indexed again although its content may be unchanged: FileBasedIndex.requestReindex
 * sets the flag, called by StubTreeLoaderImpl.processError and StubProcessingHelperBase.onInternalError when the stub tree
 * does not match the file's text (StubTextInconsistencyException). Serving the same cached or borrowed stubs again would
 * repeat the error on every reindex.
 */
private fun isRebuildRequested(content: FileContent?): Boolean = content?.file?.getUserData(IndexingDataKeys.REBUILD_REQUESTED) == true

private fun isCacheable(content: FileContentImpl, stubs: Boolean): Boolean =
  !content.isTransientContent && content.file is VirtualFileWithId &&
    (!stubs || LocalSharedIndexAllowlist.cachesStubsFor(content.fileType, content.fileName))

// A cancelled indexing must not be taken for a bad record: that would drop a good one.
private fun rethrowCancellation(e: Exception) {
  if (e is ProcessCanceledException || e is ControlFlowException || e is CancellationException) throw e
}

private fun microsSince(started: Long): Int = ((System.nanoTime() - started) / 1000).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()

// Same contract as MapReduceIndex.mapInputAndPrepareUpdate: a failing indexer is a per-file failure, not an index rebuild.
@Suppress("TooGenericExceptionCaught")
private fun <K, V> mapLikePlatform(extension: IndexExtension<K, V, FileContent>, content: FileContent): Map<K, V> {
  val data = try {
    extension.indexer.map(content)
  }
  catch (e: Exception) {
    if (e is ProcessCanceledException || e is MapReduceIndexMappingException) throw e
    throw MapReduceIndexMappingException(e, extension.javaClass)
  }
  ProgressManager.checkCanceled()
  return data
}

/** Indexes whose next clear comes from a rebuild this plugin requested only to drop its aliases. */
internal val rebuildsKeepingCache: MutableSet<String> = ConcurrentHashMap.newKeySet()

private const val VERIFY_KEY = "phantom.localsharedindex.verify.one.in"

// Counts hits of all indexes, so that "every Nth hit" is store-wide.
private val verifiedHits = AtomicLong()

private val LOG = logger<CachingIndex<*, *, *>>()

internal fun <K, V, D> wrapInCache(
  indexExtension: FileBasedIndexExtension<K, V>,
  baseIndex: UpdatableIndex<K, V, FileContent, D>,
  store: LocalSharedIndexStore,
  layoutId: String?,
): UpdatableIndex<K, V, FileContent, D> {
  val name = indexExtension.name.name
  val header = headerFor(indexExtension, layoutId)
  store.ensureHeader(name, header)
  return CachingIndex(baseIndex, name, EntryCodec.of(indexExtension), store, name == LocalSharedIndexAllowlist.STUBS, header)
}

/**
 * Entries written under another index version, hash version or storage layout are dropped before the first read.
 * Stub bytes carry ids from the serializer name storage, so the stub header also holds a fingerprint. The header also
 * holds the version of this plugin, so a cache written by another release is dropped.
 */
internal fun headerFor(indexExtension: FileBasedIndexExtension<*, *>, layoutId: String?): StoreHeader {
  val fingerprint = if (indexExtension.name.name == LocalSharedIndexAllowlist.STUBS) stubFingerprint() else 0
  // The plugin version is part of the layout: another plugin release may encode or key records differently.
  val layout = "${layoutId ?: ""}|${pluginVersion()}"
  return StoreHeader(LocalSharedIndexStore.FORMAT_VERSION, indexExtension.version, IndexedHashesSupport.getVersion(), layout, fingerprint)
}

private fun pluginVersion(): String = PluginManager.getPluginByClass(LocalSharedIndexExtension::class.java)?.version.orEmpty()
