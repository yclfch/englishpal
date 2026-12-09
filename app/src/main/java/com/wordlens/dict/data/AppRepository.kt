package com.wordlens.dict.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.wordlens.dict.mdict.DictIndexDb
import com.wordlens.dict.util.WordTextParser
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Manages imported dictionaries, word source files, metadata persistence, and file export/rename.
 */
class AppRepository(private val context: Context) {

    private val dictDir = File(context.filesDir, "dictionaries").apply { mkdirs() }
    private val wordDir = File(context.filesDir, "wordbooks").apply { mkdirs() }
    private val metaFile = File(context.filesDir, "app_metadata.json")

    private val dictionaries = mutableListOf<DictionaryMeta>()
    private val wordFiles = mutableListOf<WordFileMeta>()
    private var defaultWordbookId: String? = null

    init {
        loadMetadata()
        ensureDefaultWordbook()
    }

    @Synchronized
    fun getDictionaries(): List<DictionaryMeta> =
        dictionaries.sortedBy { it.priorityOrder }.toList()

    @Synchronized
    fun getWordFiles(): List<WordFileMeta> =
        wordFiles.sortedByDescending { it.updatedAt }.toList()

    @Synchronized
    fun getDefaultWordbookId(): String? = defaultWordbookId ?: wordFiles.firstOrNull { it.fileType == WordFileType.TXT }?.id

    @Synchronized
    fun setDefaultWordbookId(id: String) {
        defaultWordbookId = id
        saveMetadata()
    }

    fun importDictionary(uri: Uri): DictionaryMeta {
        val origName = queryDisplayName(uri) ?: "dictionary_${System.currentTimeMillis()}.mdx"
        val lower = origName.lowercase()
        val format = when {
            lower.endsWith(".mdd") -> DictFormat.MDD
            lower.endsWith(".txt") || lower.endsWith(".tsv") || lower.endsWith(".csv") -> DictFormat.TSV_TXT
            else -> DictFormat.MDX
        }

        val id = UUID.randomUUID().toString()
        val ext = when (format) {
            DictFormat.MDD -> "mdd"
            DictFormat.TSV_TXT -> "txt"
            DictFormat.MDX -> "mdx"
        }
        val storedFile = File(dictDir, "${id}.$ext")
        val dbFile = File(dictDir, "${id}.db")
        val cacheFile = File(dictDir, "${id}.meta")

        copyUriToFile(uri, storedFile)

        var title = origName.substringBeforeLast('.')
        var desc = ""
        val entryCount: Long

        try {
            when (format) {
                DictFormat.MDX -> {
                    val (header, count) = DictIndexDb.buildMdictIndex(storedFile, isMdd = false, dbFile, cacheFile)
                    if (header.title.isNotBlank() && header.title != "MDict 词典") {
                        title = header.title
                    }
                    desc = header.description
                    entryCount = count
                }
                DictFormat.MDD -> {
                    val (header, count) = DictIndexDb.buildMdictIndex(storedFile, isMdd = true, dbFile, cacheFile)
                    desc = header.description
                    entryCount = count
                }
                DictFormat.TSV_TXT -> {
                    entryCount = DictIndexDb.buildTsvIndex(storedFile, dbFile)
                }
            }
        } catch (t: Throwable) {
            storedFile.delete()
            dbFile.delete()
            cacheFile.delete()
            throw t
        }

        synchronized(this) {
            val nextOrder = (dictionaries.maxOfOrNull { it.priorityOrder } ?: -1) + 1
            val baseName = origName.substringBeforeLast('.').lowercase()

            var pairedMddId: String? = null
            if (format == DictFormat.MDX) {
                pairedMddId = dictionaries.firstOrNull {
                    it.format == DictFormat.MDD && it.fileName.substringBeforeLast('.').lowercase() == baseName
                }?.id
            }

            val meta = DictionaryMeta(
                id = id,
                displayName = title,
                fileName = origName,
                format = format,
                filePath = storedFile.absolutePath,
                indexDbPath = dbFile.absolutePath,
                metaCachePath = cacheFile.absolutePath,
                pairedMddId = pairedMddId,
                priorityOrder = nextOrder,
                enabled = true,
                entryCount = entryCount,
                title = title,
                description = desc,
                fileSizeBytes = storedFile.length()
            )
            dictionaries.add(meta)

            // If this is an MDD, auto-pair with any MDX sharing the same base filename
            if (format == DictFormat.MDD) {
                for (i in dictionaries.indices) {
                    val d = dictionaries[i]
                    if (d.format == DictFormat.MDX &&
                        d.pairedMddId == null &&
                        d.fileName.substringBeforeLast('.').lowercase() == baseName
                    ) {
                        dictionaries[i] = d.copy(pairedMddId = id)
                    }
                }
            }

            saveMetadata()
            return meta
        }
    }

    @Synchronized
    fun moveDictionaryPriority(dictId: String, moveUp: Boolean) {
        val searchable = dictionaries
            .filter { it.format != DictFormat.MDD }
            .sortedBy { it.priorityOrder }
            .toMutableList()

        val idx = searchable.indexOfFirst { it.id == dictId }
        if (idx < 0) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in searchable.indices) return

        val item = searchable.removeAt(idx)
        searchable.add(targetIdx, item)

        // Re-assign sequential priorityOrder for searchable dictionaries, keeping MDDs after
        searchable.forEachIndexed { order, d ->
            val realIdx = dictionaries.indexOfFirst { it.id == d.id }
            if (realIdx >= 0) {
                dictionaries[realIdx] = dictionaries[realIdx].copy(priorityOrder = order)
            }
        }
        val baseMddOrder = searchable.size
        dictionaries.filter { it.format == DictFormat.MDD }.forEachIndexed { idxMdd, d ->
            val realIdx = dictionaries.indexOfFirst { it.id == d.id }
            if (realIdx >= 0) {
                dictionaries[realIdx] = dictionaries[realIdx].copy(priorityOrder = baseMddOrder + idxMdd)
            }
        }
        saveMetadata()
    }

    @Synchronized
    fun toggleDictionaryEnabled(dictId: String) {
        val idx = dictionaries.indexOfFirst { it.id == dictId }
        if (idx >= 0) {
            dictionaries[idx] = dictionaries[idx].copy(enabled = !dictionaries[idx].enabled)
            saveMetadata()
        }
    }

    @Synchronized
    fun renameDictionary(dictId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val idx = dictionaries.indexOfFirst { it.id == dictId }
        if (idx >= 0) {
            val old = dictionaries[idx]
            val ext = old.fileName.substringAfterLast('.', "")
            val updatedFileName = if (ext.isNotEmpty() && !clean.endsWith(".$ext", ignoreCase = true)) {
                "$clean.$ext"
            } else {
                clean
            }
            val updatedDisplay = clean.substringBeforeLast('.').ifBlank { clean }
            dictionaries[idx] = old.copy(
                displayName = updatedDisplay,
                fileName = updatedFileName
            )
            saveMetadata()
        }
    }

    @Synchronized
    fun pairMddToMdx(mdxId: String, mddId: String?) {
        val idx = dictionaries.indexOfFirst { it.id == mdxId }
        if (idx >= 0) {
            dictionaries[idx] = dictionaries[idx].copy(pairedMddId = mddId)
            saveMetadata()
        }
    }

    @Synchronized
    fun deleteDictionary(dictId: String) {
        val removed = dictionaries.firstOrNull { it.id == dictId } ?: return
        dictionaries.removeAll { it.id == dictId }
        File(removed.filePath).delete()
        File(removed.indexDbPath).delete()
        File(removed.metaCachePath).delete()
        for (i in dictionaries.indices) {
            if (dictionaries[i].pairedMddId == dictId) {
                dictionaries[i] = dictionaries[i].copy(pairedMddId = null)
            }
        }
        saveMetadata()
    }

    fun importWordFile(uri: Uri): Pair<WordFileMeta, List<String>> {
        val origName = queryDisplayName(uri) ?: "words_${System.currentTimeMillis()}.txt"
        val lower = origName.lowercase()
        val fileType = when {
            lower.endsWith(".docx") -> WordFileType.DOCX
            lower.endsWith(".doc") -> WordFileType.DOC
            else -> WordFileType.TXT
        }

        val id = UUID.randomUUID().toString()
        val ext = when (fileType) {
            WordFileType.DOCX -> "docx"
            WordFileType.DOC -> "doc"
            WordFileType.TXT -> "txt"
        }
        val storedFile = File(wordDir, "${id}.$ext")
        copyUriToFile(uri, storedFile)

        val words = WordTextParser.readWords(storedFile, fileType)
        // Normalize legacy .doc to editable UTF-8 .txt internally if needed while keeping display extension
        val effectiveType = if (fileType == WordFileType.DOC) {
            val txtMirror = File(wordDir, "${id}.txt")
            WordTextParser.writeWords(txtMirror, WordFileType.TXT, words)
            storedFile.delete()
            WordFileType.TXT
        } else {
            fileType
        }
        val finalPath = if (fileType == WordFileType.DOC) File(wordDir, "${id}.txt").absolutePath else storedFile.absolutePath

        val meta = WordFileMeta(
            id = id,
            displayName = origName.substringBeforeLast('.').ifBlank { origName },
            fileName = if (fileType == WordFileType.DOC) "${origName.substringBeforeLast('.')}.txt" else origName,
            fileType = effectiveType,
            storedPath = finalPath,
            wordCount = words.size,
            lastViewedIndex = 0,
            isWordbook = false,
            updatedAt = System.currentTimeMillis()
        )
        synchronized(this) {
            wordFiles.add(meta)
            saveMetadata()
        }
        return meta to words
    }

    fun createTxtWordbook(name: String): WordFileMeta {
        val cleanBase = name.trim().removeSuffix(".txt").removeSuffix(".TXT").ifBlank { "新建生词本" }
        val fileName = "$cleanBase.txt"
        val id = UUID.randomUUID().toString()
        val storedFile = File(wordDir, "${id}.txt")
        storedFile.writeText("", Charsets.UTF_8)

        val meta = WordFileMeta(
            id = id,
            displayName = cleanBase,
            fileName = fileName,
            fileType = WordFileType.TXT,
            storedPath = storedFile.absolutePath,
            wordCount = 0,
            lastViewedIndex = 0,
            isWordbook = true,
            updatedAt = System.currentTimeMillis()
        )
        synchronized(this) {
            wordFiles.add(meta)
            defaultWordbookId = id
            saveMetadata()
        }
        return meta
    }

    fun loadWords(fileId: String): List<String> {
        val meta = synchronized(this) { wordFiles.firstOrNull { it.id == fileId } } ?: return emptyList()
        val file = File(meta.storedPath)
        if (!file.exists()) return emptyList()
        return WordTextParser.readWords(file, meta.fileType)
    }

    fun saveWordsToFile(fileId: String, words: List<String>, lastIndex: Int? = null) {
        val meta = synchronized(this) { wordFiles.firstOrNull { it.id == fileId } } ?: return
        val file = File(meta.storedPath)
        WordTextParser.writeWords(file, meta.fileType, words)
        synchronized(this) {
            val idx = wordFiles.indexOfFirst { it.id == fileId }
            if (idx >= 0) {
                val cur = wordFiles[idx]
                wordFiles[idx] = cur.copy(
                    wordCount = words.size,
                    lastViewedIndex = lastIndex ?: cur.lastViewedIndex.coerceAtMost((words.size - 1).coerceAtLeast(0)),
                    updatedAt = System.currentTimeMillis()
                )
                saveMetadata()
            }
        }
    }

    /**
     * Appends [word] to a .txt wordbook. Returns true if added, false if already present.
     */
    fun appendWordToWordbook(fileId: String, word: String): Boolean {
        val clean = word.trim()
        if (clean.isEmpty()) return false
        val words = loadWords(fileId).toMutableList()
        if (words.any { it.equals(clean, ignoreCase = true) }) {
            return false
        }
        words.add(clean)
        saveWordsToFile(fileId, words)
        return true
    }

    @Synchronized
    fun updateLastViewedIndex(fileId: String, index: Int) {
        val idx = wordFiles.indexOfFirst { it.id == fileId }
        if (idx >= 0) {
            wordFiles[idx] = wordFiles[idx].copy(lastViewedIndex = index.coerceAtLeast(0))
            saveMetadata()
        }
    }

    @Synchronized
    fun renameWordFile(fileId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val idx = wordFiles.indexOfFirst { it.id == fileId }
        if (idx >= 0) {
            val old = wordFiles[idx]
            val ext = when (old.fileType) {
                WordFileType.DOCX -> "docx"
                WordFileType.DOC -> "doc"
                WordFileType.TXT -> "txt"
            }
            val base = clean.removeSuffix(".$ext").removeSuffix(".${ext.uppercase()}").ifBlank { clean }
            val updatedFileName = "$base.$ext"
            wordFiles[idx] = old.copy(
                displayName = base,
                fileName = updatedFileName,
                updatedAt = System.currentTimeMillis()
            )
            saveMetadata()
        }
    }

    @Synchronized
    fun deleteWordFile(fileId: String) {
        val target = wordFiles.firstOrNull { it.id == fileId } ?: return
        wordFiles.removeAll { it.id == fileId }
        File(target.storedPath).delete()
        if (defaultWordbookId == fileId) {
            defaultWordbookId = wordFiles.firstOrNull { it.fileType == WordFileType.TXT }?.id
        }
        saveMetadata()
    }

    fun exportFileToUri(sourcePath: String, destUri: Uri) {
        val src = File(sourcePath)
        if (!src.exists()) throw IllegalStateException("文件不存在")
        context.contentResolver.openOutputStream(destUri)?.use { out ->
            src.inputStream().use { inp -> inp.copyTo(out) }
        } ?: throw IllegalStateException("无法写入目标文件")
    }

    fun prepareShareFile(sourcePath: String, exportFileName: String): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val dst = File(exportDir, exportFileName)
        File(sourcePath).copyTo(dst, overwrite = true)
        return dst
    }

    private fun ensureDefaultWordbook() {
        if (wordFiles.none { it.fileType == WordFileType.TXT }) {
            createTxtWordbook("生词本")
        }
    }

    private fun copyUriToFile(uri: Uri, dest: File) {
        context.contentResolver.openInputStream(uri)?.use { inp ->
            dest.outputStream().use { out -> inp.copyTo(out) }
        } ?: throw IllegalStateException("无法读取所选文件")
    }

    private fun queryDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    @Synchronized
    private fun saveMetadata() {
        val root = JSONObject()
        root.put("defaultWordbookId", defaultWordbookId ?: "")

        val dictArr = JSONArray()
        for (d in dictionaries) {
            dictArr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("displayName", d.displayName)
                    put("fileName", d.fileName)
                    put("format", d.format.name)
                    put("filePath", d.filePath)
                    put("indexDbPath", d.indexDbPath)
                    put("metaCachePath", d.metaCachePath)
                    put("pairedMddId", d.pairedMddId ?: "")
                    put("priorityOrder", d.priorityOrder)
                    put("enabled", d.enabled)
                    put("entryCount", d.entryCount)
                    put("title", d.title)
                    put("description", d.description)
                    put("fileSizeBytes", d.fileSizeBytes)
                    put("importedAt", d.importedAt)
                }
            )
        }
        root.put("dictionaries", dictArr)

        val wordArr = JSONArray()
        for (w in wordFiles) {
            wordArr.put(
                JSONObject().apply {
                    put("id", w.id)
                    put("displayName", w.displayName)
                    put("fileName", w.fileName)
                    put("fileType", w.fileType.name)
                    put("storedPath", w.storedPath)
                    put("wordCount", w.wordCount)
                    put("lastViewedIndex", w.lastViewedIndex)
                    put("isWordbook", w.isWordbook)
                    put("updatedAt", w.updatedAt)
                }
            )
        }
        root.put("wordFiles", wordArr)
        metaFile.writeText(root.toString(2), Charsets.UTF_8)
    }

    @Synchronized
    private fun loadMetadata() {
        if (!metaFile.exists()) return
        runCatching {
            val root = JSONObject(metaFile.readText(Charsets.UTF_8))
            defaultWordbookId = root.optString("defaultWordbookId").ifBlank { null }

            dictionaries.clear()
            val dictArr = root.optJSONArray("dictionaries") ?: JSONArray()
            for (i in 0 until dictArr.length()) {
                val o = dictArr.getJSONObject(i)
                val path = o.getString("filePath")
                if (!File(path).exists()) continue
                dictionaries.add(
                    DictionaryMeta(
                        id = o.getString("id"),
                        displayName = o.getString("displayName"),
                        fileName = o.getString("fileName"),
                        format = DictFormat.valueOf(o.getString("format")),
                        filePath = path,
                        indexDbPath = o.getString("indexDbPath"),
                        metaCachePath = o.getString("metaCachePath"),
                        pairedMddId = o.optString("pairedMddId").ifBlank { null },
                        priorityOrder = o.getInt("priorityOrder"),
                        enabled = o.optBoolean("enabled", true),
                        entryCount = o.optLong("entryCount", 0L),
                        title = o.optString("title", ""),
                        description = o.optString("description", ""),
                        fileSizeBytes = o.optLong("fileSizeBytes", 0L),
                        importedAt = o.optLong("importedAt", System.currentTimeMillis())
                    )
                )
            }

            wordFiles.clear()
            val wordArr = root.optJSONArray("wordFiles") ?: JSONArray()
            for (i in 0 until wordArr.length()) {
                val o = wordArr.getJSONObject(i)
                val path = o.getString("storedPath")
                if (!File(path).exists()) continue
                wordFiles.add(
                    WordFileMeta(
                        id = o.getString("id"),
                        displayName = o.getString("displayName"),
                        fileName = o.getString("fileName"),
                        fileType = WordFileType.valueOf(o.getString("fileType")),
                        storedPath = path,
                        wordCount = o.optInt("wordCount", 0),
                        lastViewedIndex = o.optInt("lastViewedIndex", 0),
                        isWordbook = o.optBoolean("isWordbook", false),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }
}
