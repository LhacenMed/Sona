package com.lhacenmed.sona.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.lhacenmed.sona.core.database.di.DatabaseModule
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Opens a database left by an older version as the app does: Room checks its tables, and no playlist's cover may have changed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CoverMigrationTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `an update from the last release changes no cover`() {
        val covers = mapOf("first" to "FIRST_TRACK", "stacked" to "STACKED", "last" to "LAST_TRACK", "grid" to "GRID", "image" to "IMAGE")
        assertEquals(covers, updatedFrom(48, covers))
        assertEquals(covers, updatedFrom(51, covers))
        assertEquals(covers, updatedFrom(54, covers))
    }

    @Test
    fun `the covers version 52 stacked are the first item's again`() {
        assertEquals(
            mapOf("first" to "FIRST_TRACK", "last" to "LAST_TRACK", "image" to "IMAGE"),
            updatedFrom(52, mapOf("first" to "STACKED", "last" to "LAST_TRACK", "image" to "IMAGE")),
        )
    }

    /** Each playlist's cover once a database of [version] holding [covers] is opened - Favorites, seeded as it opens, aside. */
    private fun updatedFrom(version: Int, covers: Map<String, String>): Map<String, String> {
        val file = context.getDatabasePath(SonaDatabase.FILE_NAME).apply { parentFile?.mkdirs() }
        SQLiteDatabase.deleteDatabase(file)
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val schema = Json.parseToJsonElement(File("schemas/${SonaDatabase::class.java.name}/$version.json").readText())
                .jsonObject.getValue("database").jsonObject
            schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
                val table = entity.getValue("tableName").jsonPrimitive.content
                val statements = listOf(entity) + entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
                statements.forEach { db.execSQL(it.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            covers.forEach { (name, source) ->
                db.execSQL("INSERT INTO playlists (name, isBuiltIn, createdAt, modifiedAt, coverSource) VALUES (?, 0, 1, 1, ?)", arrayOf(name, source))
            }
            db.version = version
        }
        val database = DatabaseModule.provideSonaDatabase(context)
        return try {
            database.openHelper.writableDatabase.query("SELECT name, coverSource FROM playlists WHERE isBuiltIn = 0").use { rows ->
                buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getString(1)) }
            }
        } finally {
            database.close()
        }
    }
}
