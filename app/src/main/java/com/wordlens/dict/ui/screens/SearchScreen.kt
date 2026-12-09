package com.wordlens.dict.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wordlens.dict.data.DictFormat
import com.wordlens.dict.data.DictionaryMeta
import com.wordlens.dict.data.LookupHit
import com.wordlens.dict.data.WordFileMeta
import com.wordlens.dict.data.WordLookupState
import com.wordlens.dict.ui.components.CustomDefinitionPanel
import com.wordlens.dict.ui.components.MdictWebView
import com.wordlens.dict.ui.components.SaveWordToTxtDialog

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    query: String,
    suggestions: List<String>,
    lookupState: WordLookupState,
    showAllDicts: Boolean,
    dictionaries: List<DictionaryMeta>,
    txtWordbooks: List<WordFileMeta>,
    defaultWordbookId: String?,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onToggleShowAllDicts: () -> Unit,
    onSpeakWord: (String) -> Unit,
    onLoadMddResource: (String, List<String>) -> ByteArray?,
    onPlayMddSound: (String, List<String>, String?) -> Unit,
    onSelectDefaultWordbook: (String) -> Unit,
    onCreateWordbook: (String) -> String,
    onRenameWordbook: (String, String) -> Unit,
    onSaveWordToTxt: (String, String) -> Unit,
    onSaveCustomDefinition: (String, String) -> Unit,
    onImportDictionaryClick: () -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    var showSaveDialogForWord by remember { mutableStateOf<String?>(null) }
    val activeSearchDictCount = remember(dictionaries) {
        dictionaries.count { it.enabled && it.format != DictFormat.MDD }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Search Input Bar
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("输入英文单词查询翻译...") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Outlined.Clear, contentDescription = "清空")
                        }
                    }
                    FilledTonalButton(
                        onClick = {
                            keyboard?.hide()
                            onSearch(query)
                        },
                        enabled = query.isNotBlank(),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text("查词")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                onSearch(query)
            }),
            modifier = Modifier.fillMaxWidth()
        )

        // Autocomplete Suggestions
        if (suggestions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            ElevatedCard(
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((suggestions.size.coerceAtMost(5) * 44).dp)
                ) {
                    items(suggestions) { word ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    keyboard?.hide()
                                    onSearch(word)
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = word,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (lookupState.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }

        // Empty State: No dictionaries imported yet and no active query
        if (activeSearchDictCount == 0 && lookupState.query.isBlank()) {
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
                            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "尚未导入词典",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "支持导入 .mdx、.mdd 主流词典格式以及 .txt 词表词典。\n可同时导入多本词典并自由调整查询顺位。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onImportDictionaryClick) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("导入 MDX / MDD 词典")
                        }
                    }
                }
            }
            return@Column
        }

        // Initial prompt before user searches
        if (lookupState.query.isBlank()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "已加载 $activeSearchDictCount 本词典（按顺位自动查词）",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "在上方输入英文单词即可翻译，支持一键保存到 TXT 生词本",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@Column
        }

        // Queried Word Header Card (always shows word + Save to TXT button!)
        val hit = lookupState.primaryHit
        val displayWord = hit?.matchedHeadword ?: lookupState.query

        ElevatedCard(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayWord,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!hit?.phonetic.isNullOrBlank()) {
                                Text(
                                    text = hit?.phonetic.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            AssistChip(
                                onClick = { onSpeakWord(displayWord) },
                                label = { Text("朗读", style = MaterialTheme.typography.labelMedium) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.VolumeUp,
                                        contentDescription = "发音",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }

                    // Prominent Save Word to TXT button right beside the queried word!
                    FilledTonalButton(
                        onClick = { showSaveDialogForWord = displayWord },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            Icons.Outlined.BookmarkAdd,
                            contentDescription = "保存单词",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("保存")
                    }
                }

                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    if (hit != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "命中第 ${hit.priorityRank} 顺位 · ${hit.dictionaryName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (activeSearchDictCount > 1) {
                        FilterChip(
                            selected = showAllDicts,
                            onClick = onToggleShowAllDicts,
                            label = {
                                Text(
                                    if (showAllDicts) "显示全部词典结果" else "仅显示首本命中（点击对比全部）",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Translation Body
        if (lookupState.notFound || hit == null) {
            CustomDefinitionPanel(
                word = displayWord,
                savedDefinition = lookupState.customDefinition,
                notFoundNotice = if (lookupState.searchedDictCount > 0) {
                    "在已启用的 ${lookupState.searchedDictCount} 本词典中均未找到「${lookupState.query}」"
                } else {
                    "当前未启用词典，未找到「${lookupState.query}」"
                },
                onSaveDefinition = onSaveCustomDefinition,
                modifier = Modifier.weight(1f)
            )
        } else {
            val hitsToRender: List<LookupHit> = if (showAllDicts) lookupState.allHits else listOf(hit)
            if (hitsToRender.size == 1) {
                ElevatedCard(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    MdictWebView(
                        htmlContent = hitsToRender.first().htmlContent,
                        pairedMddIds = hitsToRender.first().pairedMddIds,
                        onLoadResource = onLoadMddResource,
                        onEntryClick = { targetWord -> onSearch(targetWord) },
                        onSoundClick = { path, mdds -> onPlayMddSound(path, mdds, displayWord) },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(hitsToRender, key = { it.dictionaryId }) { item ->
                        ElevatedCard(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = "第 ${item.priorityRank} 顺位 · ${item.dictionaryName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                MdictWebView(
                                    htmlContent = item.htmlContent,
                                    pairedMddIds = item.pairedMddIds,
                                    onLoadResource = onLoadMddResource,
                                    onEntryClick = { targetWord -> onSearch(targetWord) },
                                    onSoundClick = { path, mdds -> onPlayMddSound(path, mdds, item.matchedHeadword) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(340.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    showSaveDialogForWord?.let { wordToSave ->
        SaveWordToTxtDialog(
            word = wordToSave,
            txtFiles = txtWordbooks,
            selectedWordbookId = defaultWordbookId,
            onSelectWordbook = onSelectDefaultWordbook,
            onCreateWordbook = onCreateWordbook,
            onRenameWordbook = onRenameWordbook,
            onSaveWord = onSaveWordToTxt,
            onDismiss = { showSaveDialogForWord = null }
        )
    }
}
