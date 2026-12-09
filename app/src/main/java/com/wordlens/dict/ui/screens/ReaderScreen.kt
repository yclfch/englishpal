package com.wordlens.dict.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wordlens.dict.data.WordFileMeta
import com.wordlens.dict.data.WordLookupState
import com.wordlens.dict.ui.components.CustomDefinitionPanel
import com.wordlens.dict.ui.components.MdictWebView
import com.wordlens.dict.ui.components.RenameDialog
import com.wordlens.dict.ui.components.WordListBottomSheet

@Composable
fun ReaderScreen(
    wordFiles: List<WordFileMeta>,
    activeFileId: String?,
    words: List<String>,
    currentIndex: Int,
    lookupState: WordLookupState,
    onSelectFile: (String) -> Unit,
    onImportWordFile: () -> Unit,
    onGoToIndex: (Int) -> Unit,
    onDeleteWordAt: (Int) -> Unit,
    onRenameFile: (String, String) -> Unit,
    onExportFile: (WordFileMeta) -> Unit,
    onSpeakWord: (String) -> Unit,
    onLoadMddResource: (String, List<String>) -> ByteArray?,
    onPlayMddSound: (String, List<String>, String?) -> Unit,
    onSaveCustomDefinition: (String, String) -> Unit,
    onSearchFallback: (String) -> Unit
) {
    var fileMenuExpanded by remember { mutableStateOf(false) }
    var showWordListSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    val activeFile = remember(wordFiles, activeFileId) {
        wordFiles.firstOrNull { it.id == activeFileId }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Top File Selector & File Actions Row
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = wordFiles.isNotEmpty()) { fileMenuExpanded = true }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeFile?.fileName ?: "选择或导入 TXT / Word 文件",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (activeFile != null) {
                                Text(
                                    text = "共 ${words.size} 个单词",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(Icons.Outlined.ArrowDropDown, contentDescription = "切换文件")
                    }

                    DropdownMenu(
                        expanded = fileMenuExpanded,
                        onDismissRequest = { fileMenuExpanded = false }
                    ) {
                        for (file in wordFiles) {
                            DropdownMenuItem(
                                text = { Text("${file.fileName} (${file.wordCount}词)") },
                                onClick = {
                                    fileMenuExpanded = false
                                    onSelectFile(file.id)
                                }
                            )
                        }
                    }
                }

                if (activeFile != null) {
                    IconButton(onClick = { showRenameDialog = true }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "修改文件名")
                    }
                    IconButton(onClick = { onExportFile(activeFile) }) {
                        Icon(Icons.Outlined.IosShare, contentDescription = "导出文件")
                    }
                }
                IconButton(onClick = onImportWordFile) {
                    Icon(
                        Icons.Outlined.UploadFile,
                        contentDescription = "导入 TXT 或 Word",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Empty State when no file or empty word list
        if (activeFile == null || words.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ElevatedCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Outlined.FileUpload,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (activeFile == null) "暂无打开的文本" else "「${activeFile.fileName}」当前为空",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "导入 .txt 或 Word (.docx/.doc) 后，将按顺序逐页显示序号、单词、读音和词典翻译；也可随时删除单词并自动保存。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onImportWordFile) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("导入 TXT / Word 文本")
                        }
                    }
                }
            }
            return@Column
        }

        val safeIndex = currentIndex.coerceIn(0, words.lastIndex)
        val currentWord = words[safeIndex]
        val hit = lookupState.primaryHit

        // Progress Indicator
        LinearProgressIndicator(
            progress = { (safeIndex + 1).toFloat() / words.size.toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp),
        )
        Spacer(Modifier.height(10.dp))

        // Swipeable Current Word Card (with Index, Word, Pronunciation, and Delete Button!)
        var dragAccumulated by remember(safeIndex) { mutableFloatStateOf(0f) }

        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(safeIndex, words.size) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragAccumulated < -90f && safeIndex < words.lastIndex) {
                                onGoToIndex(safeIndex + 1)
                            } else if (dragAccumulated > 90f && safeIndex > 0) {
                                onGoToIndex(safeIndex - 1)
                            }
                            dragAccumulated = 0f
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            dragAccumulated += dragAmount
                        }
                    )
                }
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Sequence Number Badge
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "序号 #${safeIndex + 1} / ${words.size}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "左右滑动或点下方翻页",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Word + Pronunciation + Prominent Delete Button beside the word
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentWord,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!hit?.phonetic.isNullOrBlank()) {
                                Text(
                                    text = hit?.phonetic.orEmpty(),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            AssistChip(
                                onClick = { onSpeakWord(currentWord) },
                                label = { Text("读音") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.VolumeUp,
                                        contentDescription = "播放读音",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    // Delete Button right beside the word -> deletes and saves modified file!
                    FilledTonalIconButton(
                        onClick = { onDeleteWordAt(safeIndex) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "删除并保存"
                        )
                    }
                }

                if (hit != null) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "第 ${hit.priorityRank} 顺位词典命中 · ${hit.dictionaryName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Translation Area
        ElevatedCard(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when {
                lookupState.isLoading -> {
                    Column(modifier = Modifier.padding(20.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        Text("正在按顺位查询词典...", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                hit != null -> {
                    MdictWebView(
                        htmlContent = hit.htmlContent,
                        pairedMddIds = hit.pairedMddIds,
                        onLoadResource = onLoadMddResource,
                        onEntryClick = { target -> onSearchFallback(target) },
                        onSoundClick = { path, mdds -> onPlayMddSound(path, mdds, currentWord) },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                    )
                }
                else -> {
                    CustomDefinitionPanel(
                        word = currentWord,
                        savedDefinition = lookupState.customDefinition,
                        notFoundNotice = "未在当前启用的词典中找到「$currentWord」",
                        onSaveDefinition = onSaveCustomDefinition,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Bottom Pagination Controls (Prev / Word List / Next)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { onGoToIndex(safeIndex - 1) },
                enabled = safeIndex > 0,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = null)
                Text("上一页")
            }

            FilledTonalButton(
                onClick = { showWordListSheet = true },
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.FormatListBulleted,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("${safeIndex + 1}/${words.size}")
            }

            Button(
                onClick = { onGoToIndex(safeIndex + 1) },
                enabled = safeIndex < words.lastIndex,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(),
                modifier = Modifier.weight(1f)
            ) {
                Text("下一页")
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
            }
        }
    }

    if (showWordListSheet && activeFile != null) {
        WordListBottomSheet(
            fileMeta = activeFile,
            words = words,
            currentIndex = currentIndex,
            onSelectIndex = onGoToIndex,
            onDeleteAtIndex = onDeleteWordAt,
            onDismiss = { showWordListSheet = false }
        )
    }

    if (showRenameDialog && activeFile != null) {
        RenameDialog(
            title = "修改文件名",
            initialName = activeFile.displayName,
            label = "新文件名",
            onDismiss = { showRenameDialog = false },
            onConfirm = { newName ->
                onRenameFile(activeFile.id, newName)
                showRenameDialog = false
            }
        )
    }
}
