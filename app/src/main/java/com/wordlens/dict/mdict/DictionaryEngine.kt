package com.wordlens.dict.mdict

import com.wordlens.dict.data.DictFormat
import com.wordlens.dict.data.DictionaryMeta
import com.wordlens.dict.data.LookupHit
import com.wordlens.dict.data.WordLookupState
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Multi-dictionary lookup engine executing sequential priority-ordered queries and MDD resource loading.
 */
class DictionaryEngine {

    private val metaCache = ConcurrentHashMap<String, CachedDictMeta>()

    fun clearCache(dictId: String) {
        metaCache.remove(dictId)
    }

    /**
     * Queries enabled searchable dictionaries strictly in priority order.
     * When [stopOnFirstHit] is true, returns immediately once a dictionary matches.
     */
    fun lookup(
        query: String,
        dictionaries: List<DictionaryMeta>,
        stopOnFirstHit: Boolean = true
    ): WordLookupState {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return WordLookupState(query = "", primaryHit = null, notFound = false)
        }

        val orderedSearchable = dictionaries
            .filter { it.enabled && it.format != DictFormat.MDD }
            .sortedBy { it.priorityOrder }

        val mddIdsAll = dictionaries
            .filter { it.enabled && it.format == DictFormat.MDD }
            .sortedBy { it.priorityOrder }
            .map { it.id }

        val hits = ArrayList<LookupHit>()
        var searched = 0

        for ((index, dict) in orderedSearchable.withIndex()) {
            searched++
            val hit = lookupInSingleDictionary(
                query = cleanQuery,
                dict = dict,
                priorityRank = index + 1,
                allMddIds = mddIdsAll
            )
            if (hit != null) {
                hits.add(hit)
                if (stopOnFirstHit) {
                    return WordLookupState(
                        query = cleanQuery,
                        primaryHit = hit,
                        allHits = hits,
                        searchedDictCount = searched,
                        notFound = false
                    )
                }
            }
        }

        return WordLookupState(
            query = cleanQuery,
            primaryHit = hits.firstOrNull(),
            allHits = hits,
            searchedDictCount = searched,
            notFound = hits.isEmpty()
        )
    }

    fun suggestWords(prefix: String, dictionaries: List<DictionaryMeta>, limit: Int = 15): List<String> {
        val clean = prefix.trim()
        if (clean.isEmpty()) return emptyList()
        val ordered = dictionaries
            .filter { it.enabled && it.format != DictFormat.MDD }
            .sortedBy { it.priorityOrder }

        val seen = LinkedHashSet<String>()
        for (dict in ordered) {
            val dbFile = File(dict.indexDbPath)
            val suggestions = DictIndexDb.suggestPrefix(dbFile, clean, limit)
            for (s in suggestions) {
                seen.add(s)
                if (seen.size >= limit) return seen.toList()
            }
        }
        return seen.toList()
    }

    fun loadMddResource(
        resourcePath: String,
        preferredMddIds: List<String>,
        allDictionaries: List<DictionaryMeta>
    ): ByteArray? {
        val byId = allDictionaries.associateBy { it.id }
        val orderedMddIds = LinkedHashSet<String>()
        orderedMddIds.addAll(preferredMddIds)
        allDictionaries
            .filter { it.format == DictFormat.MDD && it.enabled }
            .sortedBy { it.priorityOrder }
            .forEach { orderedMddIds.add(it.id) }

        for (mddId in orderedMddIds) {
            val mddMeta = byId[mddId] ?: continue
            val dbFile = File(mddMeta.indexDbPath)
            val ptr = DictIndexDb.lookupMddResource(dbFile, resourcePath) ?: continue
            val cached = getCachedMeta(mddMeta) ?: continue
            val dictFile = File(mddMeta.filePath)
            if (!dictFile.exists()) continue
            val bytes = MdictParser.readRecordBytes(
                file = dictFile,
                recordBlocks = cached.recordBlocks,
                offset = ptr.recordOffset,
                length = ptr.recordLength
            )
            if (bytes.isNotEmpty()) return bytes
        }
        return null
    }

    private fun lookupInSingleDictionary(
        query: String,
        dict: DictionaryMeta,
        priorityRank: Int,
        allMddIds: List<String>
    ): LookupHit? {
        val dbFile = File(dict.indexDbPath)
        if (!dbFile.exists()) return null

        val candidates = buildQueryCandidates(query)
        var pointers: List<IndexedRecordPointer> = emptyList()
        for (cand in candidates) {
            val found = DictIndexDb.lookupExactOrLower(dbFile, cand)
            if (found.isNotEmpty()) {
                pointers = found
                break
            }
        }
        if (pointers.isEmpty()) return null

        val pairedMdds = buildList {
            if (!dict.pairedMddId.isNullOrBlank()) add(dict.pairedMddId)
            addAll(allMddIds.filter { it != dict.pairedMddId })
        }

        if (dict.format == DictFormat.TSV_TXT) {
            val html = pointers.joinToString("<hr/>") { ptr ->
                val text = ptr.inlineText.orEmpty().replace("\n", "<br/>")
                "<div class='tsv-entry'><h3 class='headword'>${escapeHtml(ptr.keyText)}</h3><div class='def'>$text</div></div>"
            }
            return LookupHit(
                dictionaryId = dict.id,
                dictionaryName = dict.displayName,
                priorityRank = priorityRank,
                matchedHeadword = pointers.first().keyText,
                htmlContent = html,
                phonetic = extractPhonetic(html),
                header = null,
                pairedMddIds = pairedMdds
            )
        }

        val cached = getCachedMeta(dict) ?: return null
        val dictFile = File(dict.filePath)
        if (!dictFile.exists()) return null

        val parts = ArrayList<String>(pointers.size)
        var matchedWord = pointers.first().keyText

        for (ptr in pointers) {
            val resolved = resolveWithRedirects(dictFile, dbFile, cached, ptr, depth = 0)
            if (resolved.isNotBlank()) {
                parts.add(resolved)
            }
        }

        if (parts.isEmpty()) return null
        val combinedHtml = parts.joinToString("\n<hr class='entry-sep'/>\n")
        return LookupHit(
            dictionaryId = dict.id,
            dictionaryName = dict.displayName,
            priorityRank = priorityRank,
            matchedHeadword = matchedWord,
            htmlContent = combinedHtml,
            phonetic = extractPhonetic(combinedHtml),
            header = cached.header,
            pairedMddIds = pairedMdds
        )
    }

    private fun resolveWithRedirects(
        dictFile: File,
        dbFile: File,
        cached: CachedDictMeta,
        ptr: IndexedRecordPointer,
        depth: Int
    ): String {
        if (depth > 4) return ""
        val rawBytes = MdictParser.readRecordBytes(
            file = dictFile,
            recordBlocks = cached.recordBlocks,
            offset = ptr.recordOffset,
            length = ptr.recordLength
        )
        val text = MdictParser.decodeRecordText(rawBytes, cached.header).trim()
        if (text.startsWith("@@@LINK=", ignoreCase = true)) {
            val target = text.substringAfter("=").trim()
            if (target.isNotEmpty()) {
                val targetPtrs = DictIndexDb.lookupExactOrLower(dbFile, target)
                if (targetPtrs.isNotEmpty()) {
                    return resolveWithRedirects(dictFile, dbFile, cached, targetPtrs.first(), depth + 1)
                }
            }
            return ""
        }
        return text
    }

    private fun getCachedMeta(dict: DictionaryMeta): CachedDictMeta? {
        metaCache[dict.id]?.let { return it }
        val loaded = DictIndexDb.readMetaCache(File(dict.metaCachePath)) ?: return null
        metaCache[dict.id] = loaded
        return loaded
    }

    private fun buildQueryCandidates(word: String): List<String> {
        val w = word.trim()
        val lower = w.lowercase()
        val list = LinkedHashSet<String>()
        list.add(w)
        list.add(lower)
        // Simple English inflection fallbacks if exact word is missing
        if (lower.endsWith("ies") && lower.length > 4) {
            list.add(lower.dropLast(3) + "y")
        }
        if (lower.endsWith("es") && lower.length > 3) {
            list.add(lower.dropLast(2))
        }
        if (lower.endsWith("s") && lower.length > 2 && !lower.endsWith("ss")) {
            list.add(lower.dropLast(1))
        }
        if (lower.endsWith("ied") && lower.length > 4) {
            list.add(lower.dropLast(3) + "y")
        }
        if (lower.endsWith("ed") && lower.length > 3) {
            list.add(lower.dropLast(2))
            list.add(lower.dropLast(1))
        }
        if (lower.endsWith("ing") && lower.length > 4) {
            val stem = lower.dropLast(3)
            list.add(stem)
            list.add(stem + "e")
            if (stem.length >= 2 && stem.last() == stem[stem.length - 2]) {
                list.add(stem.dropLast(1))
            }
        }
        return list.toList()
    }

    companion object {
        private val PHON_CLASS_REGEX = Regex(
            """class\s*=\s*["'][^"']*(?:phon|pron|ipa|yb|phonetic)[^"']*["'][^>]*>([^<]{1,48})<""",
            RegexOption.IGNORE_CASE
        )
        private val IPA_SLASH_REGEX = Regex("""(/[^/\n\r<>]{1,36}/|\[[^\[\]\n\r<>]{1,36}\])""")
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")

        fun extractPhonetic(html: String): String? {
            if (html.isBlank()) return null
            val classMatch = PHON_CLASS_REGEX.find(html)
            if (classMatch != null) {
                val cand = classMatch.groupValues[1].trim()
                if (cand.isNotEmpty() && !cand.contains("http")) return cand
            }
            val plain = HTML_TAG_REGEX.replace(html, " ").take(400)
            val ipaMatch = IPA_SLASH_REGEX.find(plain)
            return ipaMatch?.value?.trim()?.takeIf { candidate ->
                candidate.any { ch -> ch.code in 0x0250..0x02AF || ch in "ˈˌːəɪʊæɑɔɛɜʌθðʃʒŋ" }
            }
        }

        private fun escapeHtml(s: String): String =
            s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
    }
}
