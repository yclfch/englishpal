package com.wordlens.dict

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wordlens.dict.data.DictionaryMeta
import com.wordlens.dict.data.WordFileMeta
import com.wordlens.dict.ui.AppTab
import com.wordlens.dict.ui.MainViewModel
import com.wordlens.dict.ui.screens.LibraryScreen
import com.wordlens.dict.ui.screens.ReaderScreen
import com.wordlens.dict.ui.screens.SearchScreen
import com.wordlens.dict.ui.theme.WordLensTheme

private data class PendingExport(
    val sourcePath: String,
    val fileName: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WordLensTheme {
                WordLensApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordLensApp(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val currentTab by vm.currentTab.collectAsState()
    val dictionaries by vm.dictionaries.collectAsState()
    val wordFiles by vm.wordFiles.collectAsState()
    val defaultWordbookId by vm.defaultWordbookId.collectAsState()

    val searchQuery by vm.searchQuery.collectAsState()
    val searchSuggestions by vm.searchSuggestions.collectAsState()
    val searchLookupState by vm.searchLookupState.collectAsState()
    val showAllDictsInSearch by vm.showAllDictsInSearch.collectAsState()

    val activeWordFileId by vm.activeWordFileId.collectAsState()
    val readerWords by vm.readerWords.collectAsState()
    val readerIndex by vm.readerIndex.collectAsState()
    val readerLookupState by vm.readerLookupState.collectAsState()

    val isBusy by vm.isBusy.collectAsState()
    val busyMessage by vm.busyMessage.collectAsState()
    val snackbarMessage by vm.snackbarMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var pendingExport by remember { mutableStateOf<PendingExport?>(null) }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    val importDictLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            vm.importDictionaries(uris)
        }
    }

    val importWordFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            vm.importWordFiles(uris)
        }
    }

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri: Uri? ->
        val pending = pendingExport
        pendingExport = null
        if (destUri != null && pending != null) {
            vm.exportToUri(pending.sourcePath, destUri, pending.fileName)
        }
    }

    fun startExport(sourcePath: String, fileName: String) {
        pendingExport = PendingExport(sourcePath, fileName)
        exportFileLauncher.launch(fileName)
    }

    fun startShare(sourcePath: String, fileName: String) {
        runCatching {
            val shareFile = vm.prepareShareFile(sourcePath, fileName)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                shareFile
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "导出 / 分享 $fileName"))
        }.onFailure {
            vm.showMessage("分享失败：${it.message}")
        }
    }

    val launchDictPicker = {
        importDictLauncher.launch(arrayOf("*/*"))
    }
    val launchWordFilePicker = {
        importWordFileLauncher.launch(
            arrayOf(
                "text/plain",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/msword",
                "*/*"
            )
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = when (currentTab) {
                                AppTab.SEARCH -> "WordLens · 查词"
                                AppTab.READER -> "WordLens · 文本背词"
                                AppTab.LIBRARY -> "WordLens · 词库与文件"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentTab == AppTab.SEARCH,
                        onClick = { vm.setTab(AppTab.SEARCH) },
                        icon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        label = { Text("查词") }
                    )
                    NavigationBarItem(
                        selected = currentTab == AppTab.READER,
                        onClick = { vm.setTab(AppTab.READER) },
                        icon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null) },
                        label = { Text("背词阅读") }
                    )
                    NavigationBarItem(
                        selected = currentTab == AppTab.LIBRARY,
                        onClick = { vm.setTab(AppTab.LIBRARY) },
                        icon = { Icon(Icons.Outlined.FolderCopy, contentDescription = null) },
                        label = { Text("词库与文件") }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentTab) {
                    AppTab.SEARCH -> SearchScreen(
                        query = searchQuery,
                        suggestions = searchSuggestions,
                        lookupState = searchLookupState,
                        showAllDicts = showAllDictsInSearch,
                        dictionaries = dictionaries,
                        txtWordbooks = vm.getTxtFiles(),
                        defaultWordbookId = defaultWordbookId,
                        onQueryChange = vm::onSearchQueryChange,
                        onSearch = vm::executeSearch,
                        onToggleShowAllDicts = vm::toggleShowAllDictsInSearch,
                        onSpeakWord = { w -> vm.speakWord(w) },
                        onLoadMddResource = vm::loadMddResource,
                        onPlayMddSound = vm::playMddSound,
                        onSelectDefaultWordbook = vm::selectDefaultWordbook,
                        onCreateWordbook = vm::createTxtWordbook,
                        onRenameWordbook = vm::renameWordFile,
                        onSaveWordToTxt = vm::saveWordToTxt,
                        onSaveCustomDefinition = vm::saveCustomDefinition,
                        onImportDictionaryClick = launchDictPicker
                    )

                    AppTab.READER -> ReaderScreen(
                        wordFiles = wordFiles,
                        activeFileId = activeWordFileId,
                        words = readerWords,
                        currentIndex = readerIndex,
                        lookupState = readerLookupState,
                        onSelectFile = { id -> vm.openWordFile(id, switchToReader = false) },
                        onImportWordFile = launchWordFilePicker,
                        onGoToIndex = vm::goToReaderIndex,
                        onDeleteWordAt = vm::deleteReaderWordAt,
                        onRenameFile = vm::renameWordFile,
                        onExportFile = { meta: WordFileMeta -> startExport(meta.storedPath, meta.fileName) },
                        onSpeakWord = { w -> vm.speakWord(w) },
                        onLoadMddResource = vm::loadMddResource,
                        onPlayMddSound = vm::playMddSound,
                        onSaveCustomDefinition = vm::saveCustomDefinition,
                        onSearchFallback = { target ->
                            vm.setTab(AppTab.SEARCH)
                            vm.executeSearch(target)
                        }
                    )

                    AppTab.LIBRARY -> LibraryScreen(
                        dictionaries = dictionaries,
                        wordFiles = wordFiles,
                        onImportDictionary = launchDictPicker,
                        onMoveDictPriority = vm::moveDictionaryPriority,
                        onToggleDictEnabled = vm::toggleDictionaryEnabled,
                        onRenameDict = vm::renameDictionary,
                        onPairMdd = vm::pairMdd,
                        onDeleteDict = vm::deleteDictionary,
                        onExportDict = { dict: DictionaryMeta -> startExport(dict.filePath, dict.fileName) },
                        onShareDict = { dict: DictionaryMeta -> startShare(dict.filePath, dict.fileName) },
                        onImportWordFile = launchWordFilePicker,
                        onCreateWordbook = { name -> vm.createTxtWordbook(name) },
                        onOpenWordFile = { id -> vm.openWordFile(id, switchToReader = true) },
                        onRenameWordFile = vm::renameWordFile,
                        onDeleteWordFile = vm::deleteWordFile,
                        onExportWordFile = { file: WordFileMeta -> startExport(file.storedPath, file.fileName) },
                        onShareWordFile = { file: WordFileMeta -> startShare(file.storedPath, file.fileName) }
                    )
                }
            }
        }

        if (isBusy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = busyMessage.ifBlank { "处理中，请稍候..." },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}
