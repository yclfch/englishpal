package com.wordlens.dict.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wordlens.dict.data.DictFormat
import com.wordlens.dict.data.DictionaryMeta
import com.wordlens.dict.data.WordFileMeta
import com.wordlens.dict.data.WordFileType
import com.wordlens.dict.ui.components.PairMddDialog
import com.wordlens.dict.ui.components.RenameDialog

@Composable
fun LibraryScreen(
    dictionaries: List<DictionaryMeta>,
    wordFiles: List<WordFileMeta>,
    onImportDictionary: () -> Unit,
    onMoveDictPriority: (String, Boolean) -> Unit,
    onToggleDictEnabled: (String) -> Unit,
    onRenameDict: (String, String) -> Unit,
    onPairMdd: (String, String?) -> Unit,
    onDeleteDict: (String) -> Unit,
    onExportDict: (DictionaryMeta) -> Unit,
    onShareDict: (DictionaryMeta) -> Unit,
    onImportWordFile: () -> Unit,
    onCreateWordbook: (String) -> Unit,
    onOpenWordFile: (String) -> Unit,
    onRenameWordFile: (String, String) -> Unit,
    onDeleteWordFile: (String) -> Unit,
    onExportWordFile: (WordFileMeta) -> Unit,
    onShareWordFile: (WordFileMeta) -> Unit
) {
    var selectedSegment by remember { mutableIntStateOf(0) }
    var renamingDict by remember { mutableStateOf<DictionaryMeta?>(null) }
    var pairingMdx by remember { mutableStateOf<DictionaryMeta?>(null) }
    var renamingWordFile by remember { mutableStateOf<WordFileMeta?>(null) }
    var showCreateWordbookDialog by remember { mutableStateOf(false) }

    val searchableDicts = remember(dictionaries) {
        dictionaries.filter { it.format != DictFormat.MDD }.sortedBy { it.priorityOrder }
    }
    val mddDicts = remember(dictionaries) {
        dictionaries.filter { it.format == DictFormat.MDD }.sortedBy { it.priorityOrder }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = selectedSegment == 0,
                onClick = { selectedSegment = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            ) {
                Text("词典顺序 (${searchableDicts.size})")
            }
            SegmentedButton(
                selected = selectedSegment == 1,
                onClick = { selectedSegment = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            ) {
                Text("文本与词本 (${wordFiles.size})")
            }
        }

        Spacer(Modifier.height(12.dp))

        if (selectedSegment == 0) {
            Button(
                onClick = onImportDictionary,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("导入词典 (.mdx / .mdd / .txt)")
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "查询策略：按以下顺位从第 1 本起依次查找，先命中即直接返回翻译，未命中再查下一本。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (searchableDicts.isEmpty()) {
                    item {
                        ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.MenuBook,
                                    contentDescription = null,
                                    modifier = Modifier.size(40.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(8.dp))
                                Text("尚未导入词典文件", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "点击上方按钮选择手机中的 .mdx 和配套 .mdd 文件。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(searchableDicts, key = { _, d -> d.id }) { index, dict ->
                        val pairedMddName = mddDicts.firstOrNull { it.id == dict.pairedMddId }?.displayName
                        ElevatedCard(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (dict.enabled) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    ) {
                                        Text(
                                            text = "第 ${index + 1} 顺位",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (dict.enabled) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = dict.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = dict.enabled,
                                        onCheckedChange = { onToggleDictEnabled(dict.id) }
                                    )
                                }

                                Text(
                                    text = "${dict.fileName} · ${dict.entryCount} 词条 · ${formatFileSize(dict.fileSizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (pairedMddName != null) {
                                    Text(
                                        text = "已关联资源库：$pairedMddName",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }

                                Spacer(Modifier.height(8.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row {
                                        IconButton(
                                            onClick = { onMoveDictPriority(dict.id, true) },
                                            enabled = index > 0
                                        ) {
                                            Icon(Icons.Outlined.ArrowUpward, contentDescription = "上移顺位")
                                        }
                                        IconButton(
                                            onClick = { onMoveDictPriority(dict.id, false) },
                                            enabled = index < searchableDicts.lastIndex
                                        ) {
                                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "下移顺位")
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (dict.format == DictFormat.MDX && mddDicts.isNotEmpty()) {
                                            IconButton(onClick = { pairingMdx = dict }) {
                                                Icon(Icons.Outlined.Link, contentDescription = "关联 MDD")
                                            }
                                        }
                                        IconButton(onClick = { renamingDict = dict }) {
                                            Icon(Icons.Outlined.Edit, contentDescription = "重命名")
                                        }
                                        IconButton(onClick = { onExportDict(dict) }) {
                                            Icon(Icons.Outlined.SaveAlt, contentDescription = "导出文件")
                                        }
                                        IconButton(onClick = { onShareDict(dict) }) {
                                            Icon(Icons.Outlined.IosShare, contentDescription = "分享文件")
                                        }
                                        IconButton(onClick = { onDeleteDict(dict.id) }) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = "删除词典",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (mddDicts.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "MDD 资源包（样式 / 图片 / 发音）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    itemsIndexed(mddDicts, key = { _, m -> m.id }) { _, mdd ->
                        ElevatedCard(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mdd.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${mdd.fileName} · ${mdd.entryCount} 资源 · ${formatFileSize(mdd.fileSizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { renamingDict = mdd }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "重命名")
                                }
                                IconButton(onClick = { onExportDict(mdd) }) {
                                    Icon(Icons.Outlined.SaveAlt, contentDescription = "导出")
                                }
                                IconButton(onClick = { onDeleteDict(mdd.id) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "删除",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Word Files & Wordbooks Management
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onImportWordFile,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("导入 TXT/Word")
                }
                OutlinedButton(
                    onClick = { showCreateWordbookDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("新建 TXT 词本")
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(wordFiles, key = { _, w -> w.id }) { _, file ->
                    ElevatedCard(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenWordFile(file.id) }
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.fileName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${if (file.fileType == WordFileType.DOCX) "Word 文档" else "TXT 文本"} · 共 ${file.wordCount} 个单词",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(onClick = { onOpenWordFile(file.id) }) {
                                    Text("打开背词")
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { renamingWordFile = file }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("重命名")
                                }
                                TextButton(onClick = { onExportWordFile(file) }) {
                                    Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("导出")
                                }
                                TextButton(onClick = { onShareWordFile(file) }) {
                                    Icon(Icons.Outlined.IosShare, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("分享")
                                }
                                IconButton(onClick = { onDeleteWordFile(file.id) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "删除文件",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renamingDict?.let { target ->
        RenameDialog(
            title = "修改词典名称",
            initialName = target.displayName,
            label = "词典名称",
            onDismiss = { renamingDict = null },
            onConfirm = { newName ->
                onRenameDict(target.id, newName)
                renamingDict = null
            }
        )
    }

    pairingMdx?.let { target ->
        PairMddDialog(
            mdxDict = target,
            mddList = mddDicts,
            onSelectMdd = { mddId -> onPairMdd(target.id, mddId) },
            onDismiss = { pairingMdx = null }
        )
    }

    renamingWordFile?.let { target ->
        RenameDialog(
            title = "修改文件名",
            initialName = target.displayName,
            label = "文件名",
            onDismiss = { renamingWordFile = null },
            onConfirm = { newName ->
                onRenameWordFile(target.id, newName)
                renamingWordFile = null
            }
        )
    }

    if (showCreateWordbookDialog) {
        RenameDialog(
            title = "新建 TXT 生词本",
            initialName = "",
            label = "输入文件名（如：四级核心词）",
            onDismiss = { showCreateWordbookDialog = false },
            onConfirm = { name ->
                onCreateWordbook(name)
                showCreateWordbookDialog = false
            }
        )
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
