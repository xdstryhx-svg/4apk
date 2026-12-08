/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.room

import androidx.sqlite.db.SupportSQLiteDatabase
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.update.Update
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class PhoneBuildColumnsTest {

    /** A column as Room's exported schema of [version] describes it, by table */
    private data class Column(
        val table: String,
        val name: String,
        val affinity: String,
        val notNull: Boolean
    )

    private fun schema(version: Int): Set<Column> {
        val file = File("schemas/com.aurora.store.data.room.AuroraDatabase/$version.json")
        assertThat(file.exists()).isTrue()
        val database = Json.parseToJsonElement(file.readText()).jsonObject["database"]!!.jsonObject
        return database["entities"]!!.jsonArray.flatMap { entity ->
            val table = entity.jsonObject["tableName"]!!.jsonPrimitive.content
            entity.jsonObject["fields"]!!.jsonArray.map {
                val field = it as JsonObject
                Column(
                    table = table,
                    name = field["columnName"]!!.jsonPrimitive.content,
                    affinity = field["affinity"]!!.jsonPrimitive.content,
                    // Room leaves it out for a nullable column
                    notNull = field["notNull"]?.jsonPrimitive?.boolean ?: false
                )
            }
        }.toSet()
    }

    /** The SQL [MigrationHelper.MIGRATION_19_20] runs, recorded instead of run */
    private fun migrationSql(): List<String> {
        val statements = mutableListOf<String>()
        val database = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, arguments ->
            if (method.name == "execSQL") statements += arguments[0] as String
            null
        } as SupportSQLiteDatabase
        MigrationHelper.MIGRATION_19_20.migrate(database)
        return statements
    }

    private val addColumn =
        Regex("ALTER TABLE `(\\w+)` ADD COLUMN `?(\\w+)`? (\\w+)( NOT NULL)? DEFAULT \\S+")

    @Test
    fun anUpdateAndADownloadRememberBeingAPhoneBuild() {
        val added = schema(20) - schema(19)

        assertThat(added).containsExactly(
            Column("update", "asPhone", "INTEGER", notNull = true),
            Column("download", "asPhone", "INTEGER", notNull = true)
        )
        // Nothing else changed
        assertThat(schema(20)).containsAtLeastElementsIn(schema(19))
    }

    @Test
    fun theMigrationAddsWhatTheSchemaAdds() {
        // Room checks the migrated tables against the schema when it opens the database, and
        // refuses to open it on a column the migration did not add the same way
        val migrated = migrationSql().map { statement ->
            val match = addColumn.matchEntire(statement.trim())
            assertThat(match).isNotNull()
            val (table, name, affinity, notNull) = match!!.destructured
            Column(table, name, affinity, notNull.isNotEmpty())
        }

        assertThat(migrated).containsExactlyElementsIn(schema(20) - schema(19))
    }

    @Test
    fun aDownloadOfAnUpdateIsAPhoneBuildWhenTheUpdateIs() {
        val update = Update(
            packageName = "org.mozilla.firefox",
            versionCode = 2016199487,
            versionName = "161.0.1",
            displayName = "Firefox",
            iconURL = "",
            changelog = "",
            id = 0,
            developerName = "",
            size = 1,
            updatedOn = "",
            hasValidCert = true,
            offerType = 1,
            fileList = emptyList(),
            sharedLibs = emptyList()
        )

        assertThat(Download.fromUpdate(update.copy(asPhone = true)).asPhone).isTrue()
        assertThat(Download.fromUpdate(update).asPhone).isFalse()
    }
}
