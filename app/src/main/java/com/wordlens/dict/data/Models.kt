package com.wordlens.dict.data

import com.wordlens.dict.mdict.MdictHeader

enum class DictFormat {
    MDX,
    MDD,
    TSV_TXT
}

data class DictionaryMeta(
    val id: String,
    val displayName: String,
    val fileName: String,
    val format: DictFormat,
    val filePath: String,
    val indexDbPath: String,
    val metaCachePath: String,
    val pairedMddId: String? = null,
    val priorityOrder: Int = 0,
    val enabled: Boolean = true,
    val entryCount: Long = 0L,
    val title: String = "",
    val description: String = "",
    val fileSizeBytes: Long = 0L,
    val importedAt: Long = System.currentTimeMillis()
)

enum class WordFileType {
    TXT,
    DOCX,
    DOC
}

data class WordFileMeta(
    val id: String,
    val displayName: String,
    val fileName: String,
    val fileType: WordFileType,
    val storedPath: String,
    val wordCount: Int = 0,
    val lastViewedIndex: Int = 0,
    val isWordbook: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class LookupHit(
    val dictionaryId: String,
    val dictionaryName: String,
    val priorityRank: Int,
    val matchedHeadword: String,
    val htmlContent: String,
    val phonetic: String?,
    val header: MdictHeader?,
    val pairedMddIds: List<String>
)

data class WordLookupState(
    val query: String,
    val primaryHit: LookupHit?,
    val allHits: List<LookupHit> = emptyList(),
    val searchedDictCount: Int = 0,
    val isLoading: Boolean = false,
    val notFound: Boolean = false,
    val customDefinition: String? = null
)
