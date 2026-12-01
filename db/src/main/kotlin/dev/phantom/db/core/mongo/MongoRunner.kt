// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.mongo

import com.mongodb.ConnectionString
import com.mongodb.MongoClientSettings
import com.mongodb.client.MongoClients
import com.mongodb.client.MongoCursor
import com.mongodb.client.MongoClient
import org.bson.BsonDocument
import org.bson.BsonInt64
import org.bson.BsonString
import java.util.concurrent.TimeUnit

/** Runs one command on a client that lives only for that command, so nothing stays connected between runs. */
object MongoRunner {
  const val MAX_DOCUMENTS = 500

  fun run(uri: String, database: String, command: MongoCommand): List<BsonDocument> {
    return MongoClients.create(settings(uri)).use { client -> run(client, database, command) }
  }

  internal fun run(client: MongoClient, database: String, command: MongoCommand): List<BsonDocument> {
    val db = client.getDatabase(database)
    if (command.operation == MongoOperation.SHOW_COLLECTIONS) return db.listCollectionNames().sorted().map { BsonDocument("name", BsonString(it)) }
    val collection = db.getCollection(command.collection, BsonDocument::class.java)
    return when (command.operation) {
      MongoOperation.FIND -> collection.find(command.filter).projection(command.projection).limit(MAX_DOCUMENTS).iterator().use { take(it) }
      MongoOperation.AGGREGATE -> collection.aggregate(command.pipeline).iterator().use { take(it) }
      MongoOperation.COUNT -> listOf(BsonDocument("count", BsonInt64(collection.countDocuments(command.filter))))
      MongoOperation.INSERT_ONE -> listOf(BsonDocument("insertedId", collection.insertOne(command.document!!).insertedId ?: BsonString("")))
      MongoOperation.UPDATE_MANY -> collection.updateMany(command.filter, command.document!!).let {
        listOf(BsonDocument("matchedCount", BsonInt64(it.matchedCount)).append("modifiedCount", BsonInt64(it.modifiedCount)))
      }
      MongoOperation.DELETE_MANY -> listOf(BsonDocument("deletedCount", BsonInt64(collection.deleteMany(command.filter).deletedCount)))
      MongoOperation.SHOW_COLLECTIONS -> error("handled above")
    }
  }

  /** Each database's collection names, for the schema tree. */
  fun schema(uri: String): Map<String, List<String>> = MongoClients.create(settings(uri)).use { client ->
    client.listDatabaseNames().sorted().associateWith { client.getDatabase(it).listCollectionNames().sorted() }
  }

  private fun settings(uri: String) = MongoClientSettings.builder()
    .applyConnectionString(ConnectionString(uri))
    .applyToClusterSettings { it.serverSelectionTimeout(10, TimeUnit.SECONDS) }
    .applyToSocketSettings { it.connectTimeout(10, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS) }
    .build()

  private fun take(cursor: MongoCursor<BsonDocument>): List<BsonDocument> {
    val documents = ArrayList<BsonDocument>()
    while (documents.size < MAX_DOCUMENTS && cursor.hasNext()) documents += cursor.next()
    return documents
  }
}
