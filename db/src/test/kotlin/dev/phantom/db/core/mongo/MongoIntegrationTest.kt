// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.mongo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Runs console statements against a real server; skipped unless PHANTOM_IT_MONGO holds its URI (mongodb://localhost:27027). */
class MongoIntegrationTest {
  private val uri: String? = System.getenv("PHANTOM_IT_MONGO")
  private val database = "phantom_it_" + System.nanoTime()

  @Before
  fun requireServer() = assumeTrue("PHANTOM_IT_MONGO is not set", !uri.isNullOrBlank())

  @After
  fun dropDatabase() {
    if (!uri.isNullOrBlank()) com.mongodb.client.MongoClients.create(uri).use { it.getDatabase(database).drop() }
  }

  private fun run(statement: String): MongoTable = MongoQuery.table(MongoRunner.run(uri!!, database, MongoQuery.parse(statement)))

  private fun column(table: MongoTable, name: String): List<String> = table.columns.indexOf(name).let { i -> table.rows.map { it[i] } }

  @Test
  fun statementsRunEndToEnd() {
    val inserted = run("""db.users.insertOne({"name": "ann", "age": 31, "address": {"city": "Seoul", "zip": "04524"}, "tags": ["a", "b"]})""")
    assertEquals(listOf("insertedId"), inserted.columns)
    val id = inserted.rows.single().single()
    assertEquals(listOf("ann"), column(run("""db.users.find({_id: ObjectId("$id")}, {name: 1})"""), "name"))
    run("""db.users.insertOne({name: 'bob', age: 25, address: {city: 'Busan'}})""")

    val found = run("""db.users.find({"age": {"${'$'}gt": 20}}, {"_id": 0})""")
    assertEquals(listOf("name", "age", "address.city", "address.zip", "tags"), found.columns)
    assertEquals(listOf("Seoul", "Busan"), column(found, "address.city"))
    assertEquals(listOf("04524", ""), column(found, "address.zip"))
    assertEquals("[\"a\", \"b\"]", found.rows[0][4])

    assertEquals(listOf(listOf("2")), run("db.users.countDocuments({})").rows)
    assertEquals(listOf(listOf("1")), run("""db.users.countDocuments({"address.city": "Busan"})""").rows)

    val updated = run("""db.users.updateMany({"age": {"${'$'}lt": 30}}, {"${'$'}set": {"address.city": "Daegu"}})""")
    assertEquals(listOf("matchedCount", "modifiedCount"), updated.columns)
    assertEquals(listOf(listOf("1", "1")), updated.rows)

    val grouped = run("""db.users.aggregate([{"${'$'}group": {"_id": "${'$'}address.city", "n": {"${'$'}sum": 1}}}, {"${'$'}sort": {"_id": 1}}])""")
    assertEquals(listOf("_id", "n"), grouped.columns)
    assertEquals(listOf(listOf("Daegu", "1"), listOf("Seoul", "1")), grouped.rows)

    run("db.orders.insertOne({x: 1})")
    assertEquals(listOf(listOf("orders"), listOf("users")), run("show collections").rows)
    assertTrue(MongoRunner.schema(uri!!).getValue(database).containsAll(listOf("orders", "users")))

    assertEquals(listOf(listOf("2")), run("db.users.deleteMany({})").rows)
    assertEquals(listOf(listOf("0")), run("db.users.countDocuments()").rows)
    assertTrue(run("db.users.find()").rows.isEmpty())
  }
}
