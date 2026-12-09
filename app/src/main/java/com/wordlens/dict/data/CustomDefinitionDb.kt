package com.wordlens.dict.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

/**
 * Persistent SQLite store for user-pasted/edited custom word definitions.
 */
class CustomDefinitionDb(context: Context) :
    SQLiteOpenHelper(context, "custom_definitions.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE custom_defs (
                word_lower TEXT PRIMARY KEY,
                word_display TEXT NOT NULL,
                definition TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun getDefinition(word: String): String? {
        val key = word.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return null
        readableDatabase.rawQuery(
            "SELECT definition FROM custom_defs WHERE word_lower = ? LIMIT 1",
            arrayOf(key)
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    fun saveDefinition(word: String, definition: String) {
        val cleanWord = word.trim()
        val cleanDef = definition.trim()
        if (cleanWord.isEmpty() || cleanDef.isEmpty()) return
        val key = cleanWord.lowercase(Locale.ROOT)
        val values = ContentValues().apply {
            put("word_lower", key)
            put("word_display", cleanWord)
            put("definition", cleanDef)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict(
            "custom_defs",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }
}
