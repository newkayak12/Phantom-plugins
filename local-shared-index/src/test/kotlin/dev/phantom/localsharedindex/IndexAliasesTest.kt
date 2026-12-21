// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.localsharedindex

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class IndexAliasesTest {
  private val aliases = IndexAliases()
  private val gone = HashSet<Int>()
  private val reindexed = HashSet<Int>()
  private var previous: AliasRegistry.Liveness? = null

  @Before
  fun setUp() {
    previous = AliasRegistry.liveness
    AliasRegistry.liveness = object : AliasRegistry.Liveness {
      override fun exists(fileId: Int) = fileId !in gone

      override fun reindex(fileIds: Set<Int>) {
        reindexed += fileIds
      }
    }
  }

  @After
  fun tearDown() {
    AliasRegistry.liveness = previous
  }

  private val key = ByteArray(20) { 7 }

  @Test
  fun `test a gone donor is dropped before it gets an alias`() {
    aliases.recordDonor(key, 1, 10, "F.java")
    aliases.alias(101, 1)
    assertTrue(aliases.isLive(1))
    gone += 1
    assertFalse(aliases.isLive(1))
    assertNull(aliases.donorFor(key))
    assertNull(aliases.donorOf(101))
    assertEquals(setOf(101), reindexed)
  }

  @Test
  fun `test the startup check looks only at donors with aliases`() {
    for (i in 1..5) aliases.recordDonor(ByteArray(20) { i.toByte() }, i, 10, "F$i.java")
    aliases.alias(101, 1)
    val checked = ArrayList<Int>()
    assertEquals(emptySet<Int>(), aliases.dropDonorsWhere { checked += it; false })
    assertEquals(listOf(1), checked)
  }

  // A donor looked up by one indexing thread can be indexed with other content by another before the alias is linked.
  @Test
  fun `test a donor indexed with other content since the lookup gets no alias`() {
    aliases.recordDonor(key, 1, 10, "F.java")
    val donor = aliases.donorFor(key)!!
    aliases.forgetFile(1)
    aliases.recordDonor(ByteArray(20) { 9 }, 1, 10, "F.java")
    assertFalse(aliases.aliasIfDonor(101, donor, key))
    assertNull(aliases.donorOf(101))
    assertTrue(aliases.aliasIfDonor(102, donor, ByteArray(20) { 9 }))
    assertEquals(1, aliases.donorOf(102))
  }

  // A heap dump held each key twice in one index (the forward map keeps the array it already had for an equal key, the
  // reverse map took the new one) and once more per index of the same file.
  @Test
  fun `test a key replaced by a new donor is held once`() {
    aliases.recordDonor(key, 1, 10, "F.java")
    aliases.recordDonor(key.copyOf(), 2, 10, "F.java")
    assertEquals(2, aliases.donorFor(key))
    assertSame(key, aliases.donorToken(2))
  }

  @Test
  fun `test the indexes of a file share its key`() {
    val first = AliasRegistry.of("test.share.first")
    val second = AliasRegistry.of("test.share.second")
    try {
      first.recordDonor(key, 1, 10, "F.java")
      second.recordDonor(key.copyOf(), 1, 10, "F.java")
      assertSame(key, second.donorToken(1))
      second.recordDonor(ByteArray(20) { 9 }, 2, 10, "G.java")
      assertEquals(2, second.donorFor(ByteArray(20) { 9 }))
    }
    finally {
      AliasRegistry.clear("test.share.first")
      AliasRegistry.clear("test.share.second")
    }
  }
}
