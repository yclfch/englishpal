package com.wordlens.dict.mdict

import android.database.sqlite.SQLiteDatabase
import com.wordlens.dict.data.DictFormat
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Locale

data class IndexedRecordPointer(
    val keyText: String,
    val recordOffset: Long,
    val recordLength: Long,
    val inlineText: String?
)

data class CachedDictMeta(
    val header: MdictHeader,
    val recordBlocks: List<RecordBlockInfo>
)

/**
 * Persistent SQLite index + binary record-block metadata cache for fast, low-RAM dictionary lookups.
 */
object DictIndexDb {

    fun buildMdictIndex(
        dictFile: File,
        isMdd: Boolean,
        dbFile: File,
        metaCacheFile: File
    ): Pair<MdictHeader, Long> {
        val parsed = MdictParser.parse(dictFile, isMdd = isMdd)
        writeMetaCache(metaCacheFile, parsed.header, parsed.recordBlocks)

        if (dbFile.exists()) dbFile.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            db.rawQuery("PRAGMA journal_mode=OFF", null).use { it.moveToFirst() }
            db.rawQuery("PRAGMA synchronous=OFF", null).use { it.moveToFirst() }
            db.execSQL(
                """
                CREATE TABLE entries (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    key_text TEXT NOT NULL,
                    key_lower TEXT NOT NULL,
                    record_offset INTEGER NOT NULL,
                    record_length INTEGER NOT NULL,
                    inline_text TEXT
                )
                """.trimIndent()
            )
            db.beginTransaction()
            val stmt = db.compileStatement(
                "INSERT INTO entries (key_text, key_lower, record_offset, record_length, inline_text) VALUES (?, ?, ?, ?, NULL)"
            )
            try {
                for (entry in parsed.entries) {
                    val cleanKey = entry.keyText.trim()
                    if (cleanKey.isEmpty()) continue
                    val normalized = if (isMdd) {
                        normalizeMddKey(cleanKey)
                    } else {
                        cleanKey.lowercase(Locale.ROOT)
                    }
                    stmt.bindString(1, cleanKey)
                    stmt.bindString(2, normalized)
                    stmt.bindLong(3, entry.recordOffset)
                    stmt.bindLong(4, entry.recordLength)
                    stmt.executeInsert()
                }
                db.setTransactionSuccessful()
            } finally {
                stmt.close()
                db.endTransaction()
            }
            db.execSQL("CREATE INDEX idx_entries_lower ON entries(key_lower)")
            db.execSQL("CREATE INDEX idx_entries_exact ON entries(key_text)")
        } finally {
            db.close()
        }
        return parsed.header to parsed.entries.size.toLong()
    }

    fun buildTsvIndex(
        txtFile: File,
        dbFile: File
    ): Long {
        if (dbFile.exists()) dbFile.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        var count = 0L
        try {
            db.rawQuery("PRAGMA synchronous=OFF", null).use { it.moveToFirst() }
            db.execSQL(
                """
                CREATE TABLE entries (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    key_text TEXT NOT NULL,
                    key_lower TEXT NOT NULL,
                    record_offset INTEGER NOT NULL,
                    record_length INTEGER NOT NULL,
                    inline_text TEXT
                )
                """.trimIndent()
            )
            db.beginTransaction()
            val stmt = db.compileStatement(
                "INSERT INTO entries (key_text, key_lower, record_offset, record_length, inline_text) VALUES (?, ?, 0, 0, ?)"
            )
            try {
                txtFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { rawLine ->
                        val line = rawLine.trim()
                        if (line.isEmpty() || line.startsWith("#")) return@forEach
                        val tabIdx = line.indexOf('\t')
                        val sepIdx = if (tabIdx > 0) tabIdx else line.indexOf("  ")
                        if (sepIdx > 0) {
                            val word = line.substring(0, sepIdx).trim()
                            val def = line.substring(sepIdx).trim()
                            if (word.isNotEmpty() && def.isNotEmpty()) {
                                stmt.bindString(1, word)
                                stmt.bindString(2, word.lowercase(Locale.ROOT))
                                stmt.bindString(3, def)
                                stmt.executeInsert()
                                count++
                            }
                        }
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                stmt.close()
                db.endTransaction()
            }
            db.execSQL("CREATE INDEX idx_entries_lower ON entries(key_lower)")
        } finally {
            db.close()
        }
        return count
    }

    fun lookupExactOrLower(dbFile: File, query: String): List<IndexedRecordPointer> {
        if (!dbFile.exists()) return emptyList()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val lower = trimmed.lowercase(Locale.ROOT)
        val results = ArrayList<IndexedRecordPointer>()
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            // Try exact case match first, then case-insensitive
            db.rawQuery(
                "SELECT key_text, record_offset, record_length, inline_text FROM entries WHERE key_text = ? LIMIT 8",
                arrayOf(trimmed)
            ).use { c ->
                while (c.moveToNext()) {
                    results.add(
                        IndexedRecordPointer(
                            keyText = c.getString(0),
                            recordOffset = c.getLong(1),
                            recordLength = c.getLong(2),
                            inlineText = if (c.isNull(3)) null else c.getString(3)
                        )
                    )
                }
            }
            if (results.isEmpty()) {
                db.rawQuery(
                    "SELECT key_text, record_offset, record_length, inline_text FROM entries WHERE key_lower = ? LIMIT 8",
                    arrayOf(lower)
                ).use { c ->
                    while (c.moveToNext()) {
                        results.add(
                            IndexedRecordPointer(
                                keyText = c.getString(0),
                                recordOffset = c.getLong(1),
                                recordLength = c.getLong(2),
                                inlineText = if (c.isNull(3)) null else c.getString(3)
                            )
                        )
                    }
                }
            }
        } finally {
            db.close()
        }
        return results
    }

    fun lookupMddResource(dbFile: File, resourcePath: String): IndexedRecordPointer? {
        if (!dbFile.exists()) return null
        val norm = normalizeMddKey(resourcePath)
        val candidates = listOf(norm, "\\$norm", "/$norm", resourcePath.trim())
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            for (cand in candidates) {
                db.rawQuery(
                    "SELECT key_text, record_offset, record_length, inline_text FROM entries WHERE key_lower = ? LIMIT 1",
                    arrayOf(cand.lowercase(Locale.ROOT))
                ).use { c ->
                    if (c.moveToFirst()) {
                        return IndexedRecordPointer(
                            keyText = c.getString(0),
                            recordOffset = c.getLong(1),
                            recordLength = c.getLong(2),
                            inlineText = if (c.isNull(3)) null else c.getString(3)
                        )
                    }
                }
            }
        } finally {
            db.close()
        }
        return null
    }

    fun suggestPrefix(dbFile: File, prefix: String, limit: Int = 15): List<String> {
        if (!dbFile.exists()) return emptyList()
        val norm = prefix.trim().lowercase(Locale.ROOT)
        if (norm.isEmpty()) return emptyList()
        val endBound = norm + "\uffff"
        val list = ArrayList<String>(limit)
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            db.rawQuery(
                "SELECT DISTINCT key_text FROM entries WHERE key_lower >= ? AND key_lower < ? ORDER BY key_lower LIMIT ?",
                arrayOf(norm, endBound, limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    list.add(c.getString(0))
                }
            }
        } finally {
            db.close()
        }
        return list
    }

    fun normalizeMddKey(raw: String): String {
        return raw.trim()
            .replace('\\', '/')
            .trimStart('/')
            .lowercase(Locale.ROOT)
    }

    private fun writeLongString(out: DataOutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    private fun readLongString(inp: DataInputStream): String {
        val len = inp.readInt()
        if (len <= 0) return ""
        val bytes = ByteArray(len)
        inp.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    fun writeMetaCache(file: File, header: MdictHeader, blocks: List<RecordBlockInfo>) {
        DataOutputStream(BufferedOutputStream(file.outputStream())).use { out ->
            out.writeInt(2) // schema version
            writeLongString(out, header.title)
            writeLongString(out, header.description)
            writeLongString(out, header.encodingName)
            out.writeFloat(header.version)
            out.writeInt(header.encryptedFlags)
            out.writeInt(header.styleSheet.size)
            for ((k, v) in header.styleSheet) {
                writeLongString(out, k)
                writeLongString(out, v.first)
                writeLongString(out, v.second)
            }
            out.writeInt(blocks.size)
            for (b in blocks) {
                out.writeLong(b.fileOffset)
                out.writeLong(b.compressedSize)
                out.writeLong(b.decompressedSize)
                out.writeLong(b.virtualOffset)
            }
        }
    }

    fun readMetaCache(file: File): CachedDictMeta? {
        if (!file.exists()) return null
        return runCatching {
            DataInputStream(BufferedInputStream(file.inputStream())).use { inp ->
                val schema = inp.readInt()
                if (schema != 2) return null
                val title = readLongString(inp)
                val description = readLongString(inp)
                val encoding = readLongString(inp)
                val version = inp.readFloat()
                val encrypted = inp.readInt()
                val styleCount = inp.readInt()
                val styleMap = LinkedHashMap<String, Pair<String, String>>(styleCount)
                repeat(styleCount) {
                    val k = readLongString(inp)
                    val p = readLongString(inp)
                    val s = readLongString(inp)
                    styleMap[k] = p to s
                }
                val blockCount = inp.readInt()
                val blocks = ArrayList<RecordBlockInfo>(blockCount)
                repeat(blockCount) {
                    blocks.add(
                        RecordBlockInfo(
                            fileOffset = inp.readLong(),
                            compressedSize = inp.readLong(),
                            decompressedSize = inp.readLong(),
                            virtualOffset = inp.readLong()
                        )
                    )
                }
                CachedDictMeta(
                    header = MdictHeader(
                        title = title,
                        description = description,
                        encodingName = encoding,
                        version = version,
                        encryptedFlags = encrypted,
                        styleSheet = styleMap
                    ),
                    recordBlocks = blocks
                )
            }
        }.getOrNull()
    }
}
