package com.jpishimwe.syncplayer.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Checks the schema version against `app/schemas/` and the registered migrations (#176). Reads the
 * sources, relative to `app/`, because Room's annotation is not kept at runtime. A build writes the
 * newest JSON itself, so this cannot tell that it was not committed: look at `git status`.
 */
class ExportedSchemaTest {
    private val sources = "src/main/java/com/jpishimwe/syncplayer"

    private val version =
        Regex("""^ {4}version = (\d+),$""", RegexOption.MULTILINE)
            .findAll(File("$sources/data/local/SyncPlayerDatabase.kt").readText())
            .single()
            .groupValues[1]
            .toInt()

    private fun schema(version: Int) =
        File("schemas/${SyncPlayerDatabase::class.java.name}/$version.json")

    @Test
    fun `every version since the first export has a schema`() {
        val exported =
            checkNotNull(schema(version).parentFile?.listFiles()).map {
                it.nameWithoutExtension.toInt()
            }

        assertEquals((FIRST_EXPORTED..version).toList(), exported.sorted())
    }

    @Test
    fun `every step up to the current version is registered`() {
        val registered =
            Regex("""^\s*\)?\.addMigrations\(MIGRATION_(\d+)_(\d+)\)""", RegexOption.MULTILINE)
                .findAll(File("$sources/di/DatabaseModule.kt").readText())
                .map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
                .toList()

        assertEquals((FIRST_MIGRATED until version).map { it to it + 1 }, registered)
    }

    @Test
    fun `20 to 21 runs exactly the index statements that Room generates`() {
        val statements = mutableListOf<String>()
        val db = mockk<SupportSQLiteDatabase>()
        every { db.execSQL(capture(statements)) } returns Unit
        MIGRATION_20_21.migrate(db)

        assertEquals(indexSql(21) - indexSql(20), statements.toSet())
        assertEquals(2, statements.size)
    }

    private fun indexSql(version: Int): Set<String> {
        var table = ""
        return buildSet {
            schema(version).forEachLine { line ->
                val (key, value) =
                    Regex("""^\s*"(tableName|createSql)": "(.*)",?$""").find(line)?.destructured
                        ?: return@forEachLine
                if (key == "tableName") {
                    table = value
                } else if (Regex("^CREATE (UNIQUE )?INDEX").containsMatchIn(value)) {
                    add(value.replace("\${TABLE_NAME}", table))
                }
            }
        }
    }

    private companion object {
        /** Versions before 20 were never exported. */
        const val FIRST_EXPORTED = 20

        /** The oldest version the app still upgrades from. */
        const val FIRST_MIGRATED = 4
    }
}
