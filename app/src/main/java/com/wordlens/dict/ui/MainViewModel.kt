package com.wordlens.dict.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wordlens.dict.data.AppRepository
import com.wordlens.dict.data.CustomDefinitionDb
import com.wordlens.dict.data.DictionaryMeta
import com.wordlens.dict.data.WordFileMeta
import com.wordlens.dict.data.WordFileType
import com.wordlens.dict.data.WordLookupState
import com.wordlens.dict.mdict.DictionaryEngine
import com.wordlens.dict.util.TtsAudioManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AppTab {
    SEARCH,
    READER,
    LIBRARY
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppRepository(application)
    private val customDefDb = CustomDefinitionDb(application)
    private val engine = DictionaryEngine()
    private val audioManager = TtsAudioManager(application)

    private val _currentTab = MutableStateFlow(AppTab.SEARCH)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _dictionaries = MutableStateFlow<List<DictionaryMeta>>(emptyList())
    val dictionaries: StateFlow<List<DictionaryMeta>> = _dictionaries.asStateFlow()

    private val _wordFiles = MutableStateFlow<List<WordFileMeta>>(emptyList())
    val wordFiles: StateFlow<List<WordFileMeta>> = _wordFiles.asStateFlow()

    private val _defaultWordbookId = MutableStateFlow<String?>(null)
    val defaultWordbookId: StateFlow<String?> = _defaultWordbookId.asStateFlow()

    // Search screen states
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val searchSuggestions: StateFlow<List<String>> = _searchSuggestions.asStateFlow()

    private val _searchLookupState = MutableStateFlow(WordLookupState(query = "", primaryHit = null))
    val searchLookupState: StateFlow<WordLookupState> = _searchLookupState.asStateFlow()

    private val _showAllDictsInSearch = MutableStateFlow(false)
    val showAllDictsInSearch: StateFlow<Boolean> = _showAllDictsInSearch.asStateFlow()

    // Reader screen states
    private val _activeWordFileId = MutableStateFlow<String?>(null)
    val activeWordFileId: StateFlow<String?> = _activeWordFileId.asStateFlow()

    private val _readerWords = MutableStateFlow<List<String>>(emptyList())
    val readerWords: StateFlow<List<String>> = _readerWords.asStateFlow()

    private val _readerIndex = MutableStateFlow(0)
    val readerIndex: StateFlow<Int> = _readerIndex.asStateFlow()

    private val _readerLookupState = MutableStateFlow(WordLookupState(query = "", primaryHit = null))
    val readerLookupState: StateFlow<WordLookupState> = _readerLookupState.asStateFlow()

    // UI feedback states
    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _busyMessage = MutableStateFlow("")
    val busyMessage: StateFlow<String> = _busyMessage.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        refreshLists()
        // Auto-open the first non-empty word file if any
        val firstNonEmpty = repository.getWordFiles().firstOrNull { it.wordCount > 0 }
        if (firstNonEmpty != null) {
            openWordFile(firstNonEmpty.id, switchToReader = false)
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioManager.release()
    }

    fun setTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun refreshLists() {
        _dictionaries.value = repository.getDictionaries()
        _wordFiles.value = repository.getWordFiles()
        _defaultWordbookId.value = repository.getDefaultWordbookId()
    }

    // --- Search Actions ---

    fun onSearchQueryChange(newQuery: String) {
        _searchQuery.value = newQuery
        if (newQuery.isBlank()) {
            _searchSuggestions.value = emptyList()
            return
        }
        val dicts = _dictionaries.value
        viewModelScope.launch(Dispatchers.IO) {
            val suggestions = engine.suggestWords(newQuery, dicts, limit = 12)
            _searchSuggestions.value = suggestions
        }
    }

    fun executeSearch(word: String = _searchQuery.value) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        _searchQuery.value = clean
        _searchSuggestions.value = emptyList()
        _searchLookupState.value = _searchLookupState.value.copy(query = clean, isLoading = true)

        val dicts = _dictionaries.value
        val stopOnFirst = !_showAllDictsInSearch.value
        viewModelScope.launch(Dispatchers.IO) {
            val result = engine.lookup(clean, dicts, stopOnFirstHit = stopOnFirst)
            val customDef = customDefDb.getDefinition(clean)
            _searchLookupState.value = result.copy(customDefinition = customDef)
        }
    }

    fun toggleShowAllDictsInSearch() {
        _showAllDictsInSearch.value = !_showAllDictsInSearch.value
        if (_searchQuery.value.isNotBlank()) {
            executeSearch(_searchQuery.value)
        }
    }

    // --- Reader Actions ---

    fun openWordFile(fileId: String, switchToReader: Boolean = true) {
        val meta = _wordFiles.value.firstOrNull { it.id == fileId } ?: repository.getWordFiles().firstOrNull { it.id == fileId } ?: return
        _activeWordFileId.value = fileId
        if (switchToReader) {
            _currentTab.value = AppTab.READER
        }
        viewModelScope.launch(Dispatchers.IO) {
            val words = repository.loadWords(fileId)
            _readerWords.value = words
            val idx = meta.lastViewedIndex.coerceIn(0, (words.size - 1).coerceAtLeast(0))
            _readerIndex.value = idx
            lookupReaderWordAt(idx, words)
        }
    }

    fun goToReaderIndex(index: Int) {
        val words = _readerWords.value
        if (words.isEmpty()) return
        val clamped = index.coerceIn(0, words.lastIndex)
        _readerIndex.value = clamped
        _activeWordFileId.value?.let { fileId ->
            viewModelScope.launch(Dispatchers.IO) {
                repository.updateLastViewedIndex(fileId, clamped)
            }
        }
        lookupReaderWordAt(clamped, words)
    }

    fun deleteReaderWordAt(index: Int) {
        val fileId = _activeWordFileId.value ?: return
        val currentWords = _readerWords.value.toMutableList()
        if (index !in currentWords.indices) return
        val removedWord = currentWords.removeAt(index)
        val newIndex = if (currentWords.isEmpty()) 0 else index.coerceAtMost(currentWords.lastIndex)

        _readerWords.value = currentWords
        _readerIndex.value = newIndex

        viewModelScope.launch(Dispatchers.IO) {
            repository.saveWordsToFile(fileId, currentWords, lastIndex = newIndex)
            withContext(Dispatchers.Main) {
                refreshLists()
                _snackbarMessage.value = "已删除「$removedWord」并保存文件"
            }
            lookupReaderWordAt(newIndex, currentWords)
        }
    }

    private fun lookupReaderWordAt(index: Int, words: List<String>) {
        if (words.isEmpty() || index !in words.indices) {
            _readerLookupState.value = WordLookupState(query = "", primaryHit = null)
            return
        }
        val word = words[index]
        _readerLookupState.value = WordLookupState(query = word, primaryHit = null, isLoading = true)
        val dicts = _dictionaries.value
        viewModelScope.launch(Dispatchers.IO) {
            val res = engine.lookup(word, dicts, stopOnFirstHit = true)
            val customDef = customDefDb.getDefinition(word)
            _readerLookupState.value = res.copy(customDefinition = customDef)
        }
    }

    fun saveCustomDefinition(word: String, definition: String) {
        val cleanWord = word.trim()
        val cleanDef = definition.trim()
        if (cleanWord.isEmpty() || cleanDef.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            customDefDb.saveDefinition(cleanWord, cleanDef)
            withContext(Dispatchers.Main) {
                if (_searchLookupState.value.query.equals(cleanWord, ignoreCase = true)) {
                    _searchLookupState.value = _searchLookupState.value.copy(customDefinition = cleanDef)
                }
                if (_readerLookupState.value.query.equals(cleanWord, ignoreCase = true)) {
                    _readerLookupState.value = _readerLookupState.value.copy(customDefinition = cleanDef)
                }
                _snackbarMessage.value = "已保存「$cleanWord」的自定义释义"
            }
        }
    }

    // --- Wordbook / Save Word Actions ---

    fun selectDefaultWordbook(fileId: String) {
        repository.setDefaultWordbookId(fileId)
        _defaultWordbookId.value = fileId
    }

    fun createTxtWordbook(name: String): String {
        val meta = repository.createTxtWordbook(name)
        refreshLists()
        _snackbarMessage.value = "已创建文件「${meta.fileName}」"
        return meta.id
    }

    fun saveWordToTxt(fileId: String, word: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val added = repository.appendWordToWordbook(fileId, word)
            val fileName = repository.getWordFiles().firstOrNull { it.id == fileId }?.fileName ?: "TXT文件"
            withContext(Dispatchers.Main) {
                refreshLists()
                if (_activeWordFileId.value == fileId) {
                    _readerWords.value = repository.loadWords(fileId)
                }
                _snackbarMessage.value = if (added) {
                    "已保存「$word」到 $fileName"
                } else {
                    "「$word」已在 $fileName 中"
                }
            }
        }
    }

    // --- Import / Manage / Rename / Export ---

    fun importDictionaries(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _isBusy.value = true
            var successCount = 0
            var lastError: String? = null
            for ((i, uri) in uris.withIndex()) {
                _busyMessage.value = "正在解析并建立词典索引 (${i + 1}/${uris.size})..."
                runCatching {
                    repository.importDictionary(uri)
                    successCount++
                }.onFailure { err ->
                    lastError = err.message ?: "词典解析失败"
                }
            }
            withContext(Dispatchers.Main) {
                _isBusy.value = false
                _busyMessage.value = ""
                refreshLists()
                if (_searchQuery.value.isNotBlank()) executeSearch()
                if (_readerWords.value.isNotEmpty()) lookupReaderWordAt(_readerIndex.value, _readerWords.value)
                _snackbarMessage.value = when {
                    lastError != null && successCount == 0 -> "导入失败：$lastError"
                    lastError != null -> "成功导入 $successCount 个，部分失败：$lastError"
                    else -> "成功导入 $successCount 本词典"
                }
            }
        }
    }

    fun importWordFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _isBusy.value = true
            _busyMessage.value = "正在解析文本单词..."
            var firstImportedId: String? = null
            var totalWords = 0
            var lastError: String? = null
            for (uri in uris) {
                runCatching {
                    val (meta, words) = repository.importWordFile(uri)
                    if (firstImportedId == null) firstImportedId = meta.id
                    totalWords += words.size
                }.onFailure { err ->
                    lastError = err.message ?: "文件解析失败"
                }
            }
            withContext(Dispatchers.Main) {
                _isBusy.value = false
                _busyMessage.value = ""
                refreshLists()
                if (firstImportedId != null) {
                    openWordFile(firstImportedId!!, switchToReader = true)
                    _snackbarMessage.value = "已导入文本，共提取 $totalWords 个单词"
                } else if (lastError != null) {
                    _snackbarMessage.value = "导入失败：$lastError"
                }
            }
        }
    }

    fun moveDictionaryPriority(dictId: String, moveUp: Boolean) {
        repository.moveDictionaryPriority(dictId, moveUp)
        refreshLists()
        if (_searchQuery.value.isNotBlank()) executeSearch()
        if (_readerWords.value.isNotEmpty()) lookupReaderWordAt(_readerIndex.value, _readerWords.value)
    }

    fun toggleDictionaryEnabled(dictId: String) {
        repository.toggleDictionaryEnabled(dictId)
        refreshLists()
        if (_searchQuery.value.isNotBlank()) executeSearch()
        if (_readerWords.value.isNotEmpty()) lookupReaderWordAt(_readerIndex.value, _readerWords.value)
    }

    fun renameDictionary(dictId: String, newName: String) {
        repository.renameDictionary(dictId, newName)
        refreshLists()
        _snackbarMessage.value = "词典已重命名"
    }

    fun pairMdd(mdxId: String, mddId: String?) {
        repository.pairMddToMdx(mdxId, mddId)
        refreshLists()
        _snackbarMessage.value = "已更新 MDD 资源关联"
    }

    fun deleteDictionary(dictId: String) {
        engine.clearCache(dictId)
        repository.deleteDictionary(dictId)
        refreshLists()
        _snackbarMessage.value = "已删除词典"
    }

    fun renameWordFile(fileId: String, newName: String) {
        repository.renameWordFile(fileId, newName)
        refreshLists()
        _snackbarMessage.value = "文件名已修改"
    }

    fun deleteWordFile(fileId: String) {
        repository.deleteWordFile(fileId)
        refreshLists()
        if (_activeWordFileId.value == fileId) {
            val next = _wordFiles.value.firstOrNull()
            if (next != null) {
                openWordFile(next.id, switchToReader = false)
            } else {
                _activeWordFileId.value = null
                _readerWords.value = emptyList()
                _readerLookupState.value = WordLookupState("", null)
            }
        }
        _snackbarMessage.value = "文件已删除"
    }

    fun exportToUri(sourcePath: String, destUri: Uri, fileName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.exportFileToUri(sourcePath, destUri)
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    _snackbarMessage.value = "已导出：$fileName"
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    _snackbarMessage.value = "导出失败：${err.message}"
                }
            }
        }
    }

    fun prepareShareFile(sourcePath: String, exportFileName: String): File {
        return repository.prepareShareFile(sourcePath, exportFileName)
    }

    // --- Audio & MDD Resource helpers ---

    fun speakWord(word: String, ukAccent: Boolean = false) {
        audioManager.speakWord(word, ukAccent)
    }

    fun loadMddResource(path: String, preferredMddIds: List<String>): ByteArray? {
        return engine.loadMddResource(path, preferredMddIds, _dictionaries.value)
    }

    fun playMddSound(path: String, preferredMddIds: List<String>, fallbackWord: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = engine.loadMddResource(path, preferredMddIds, _dictionaries.value)
            val ext = path.substringAfterLast('.', "mp3").lowercase()
            withContext(Dispatchers.Main) {
                if (bytes != null && bytes.isNotEmpty()) {
                    audioManager.playBytes(bytes, ext, fallbackWord)
                } else if (!fallbackWord.isNullOrBlank()) {
                    audioManager.speakWord(fallbackWord)
                }
            }
        }
    }

    fun getTxtFiles(): List<WordFileMeta> =
        _wordFiles.value.filter { it.fileType == WordFileType.TXT }
}
