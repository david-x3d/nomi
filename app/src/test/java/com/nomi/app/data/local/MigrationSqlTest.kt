package com.nomi.app.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Compares what the 9 -> 10 migration executes with the schema Room exported. It needs no device,
 * so a forgotten column fails here first; NomiMigrationTest runs the same migration on SQLite.
 */
class MigrationSqlTest {
    private fun entities(version: Int) =
        Json.parseToJsonElement(File("schemas/com.nomi.app.data.local.NomiDatabase/$version.json").readText())
            .jsonObject.getValue("database").jsonObject.getValue("entities").jsonArray.map { it.jsonObject }
            .associateBy { it.getValue("tableName").jsonPrimitive.content }

    private fun normalized(sql: String) = sql.replace(Regex("\\s+"), " ").replace("( ", "(").replace(" )", ")").trim()

    private val executed: List<String> = buildList {
        val db = Proxy.newProxyInstance(
            javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL") add(normalized(args[0] as String))
            null
        } as SupportSQLiteDatabase
        NomiDatabase.MIGRATION_9_10.migrate(db)
    }

    @Test
    fun `new tables and indices are created exactly as exported`() {
        val before = entities(9)
        entities(10).filterKeys { it !in before }.forEach { (table, entity) ->
            val statements = listOf(entity.getValue("createSql").jsonPrimitive.content) +
                entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject.getValue("createSql").jsonPrimitive.content }
            statements.map { normalized(it.replace("\${TABLE_NAME}", table)) }.forEach { expected ->
                assertTrue("missing: $expected\nexecuted: $executed", expected in executed)
            }
        }
    }

    @Test
    fun `every column added to an old table is altered in`() {
        val before = entities(9)
        fun columns(entity: Map<String, kotlinx.serialization.json.JsonElement>) =
            entity.getValue("fields").jsonArray.map { it.jsonObject }.associateBy { it.getValue("columnName").jsonPrimitive.content }
        val expected = entities(10).filterKeys { it in before }.flatMap { (table, entity) ->
            val old = columns(before.getValue(table))
            columns(entity).filterKeys { it !in old }.map { (column, field) ->
                buildString {
                    append("ALTER TABLE `$table` ADD COLUMN `$column` ${field.getValue("affinity").jsonPrimitive.content}")
                    if (field["notNull"]?.jsonPrimitive?.content == "true") append(" NOT NULL")
                    field["defaultValue"]?.jsonPrimitive?.content?.let { append(" DEFAULT $it") }
                }
            }
        }
        assertEquals(expected.toSet(), executed.filter { it.startsWith("ALTER TABLE") }.toSet())
    }
}
