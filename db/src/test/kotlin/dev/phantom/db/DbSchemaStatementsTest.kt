// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db

import dev.phantom.db.core.exec.DbSchemaStatements
import junit.framework.TestCase

class DbSchemaStatementsTest : TestCase() {
  private fun target(sql: String) = DbSchemaStatements.target(sql)

  fun testMySqlAndSqlServerUse() {
    assertEquals("shop", target("USE shop"))
    assertEquals("shop", target("use shop;"))
    assertEquals("my shop", target("USE `my shop`"))
    assertEquals("Sales DB", target("USE [Sales DB]"))
  }

  fun testPostgresSearchPathAndSetSchema() {
    assertEquals("app", target("SET search_path TO app"))
    assertEquals("app", target("set SEARCH_PATH = app, public"))
    assertEquals("My App", target("SET search_path TO \"My App\", public"))
    assertEquals("app", target("SET SCHEMA 'app'"))
  }

  fun testOracleCurrentSchema() {
    assertEquals("HR", target("ALTER SESSION SET CURRENT_SCHEMA = HR"))
    assertEquals("hr", target("alter session set current_schema=\"hr\""))
  }

  fun testH2Db2DerbySetSchema() {
    assertEquals("b", target("SET SCHEMA b"))
    assertEquals("B", target("set schema \"B\""))
    assertEquals("X\"Y", target("SET SCHEMA \"X\"\"Y\""))
  }

  fun testOtherStatementsAreNotSwitches() {
    assertNull(target("SELECT 1"))
    assertNull(target("SET autocommit = 0"))
    assertNull(target("USE"))
    assertNull(target("USE a b"))
    assertNull(target("SET SCHEMA"))
    assertNull(target("ALTER SESSION SET NLS_DATE_FORMAT = 'YYYY'"))
  }
}
