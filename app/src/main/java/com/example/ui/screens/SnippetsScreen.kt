package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Input
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.enterprise.CodeSnippet
import com.example.enterprise.ScratchpadTab
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.StudioEmptyState
import com.example.ui.components.rememberCopyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

/**
 * Tier 8 Feature 92: Reusable Code Snippet Library & Multi-Tab Scratchpad.
 */
@Composable
fun SnippetsScreen(
    snippets: List<CodeSnippet>,
    scratchpads: List<ScratchpadTab>,
    hasOpenFile: Boolean,
    onAddSnippet: (CodeSnippet) -> Unit,
    onDeleteSnippet: (String) -> Unit,
    onInsertIntoEditor: (String) -> Unit,
    onUpdateScratchpad: (ScratchpadTab) -> Unit,
    onAddScratchpadTab: () -> Unit,
    onDeleteScratchpadTab: (String) -> Unit
) {
    val ext = LocalAnvilColors.current
    val copyToClipboard = rememberCopyToClipboard()
    var activeTab by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var selectedLang by remember { mutableStateOf("All") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var activePadIndex by remember { mutableIntStateOf(0) }

    val languages = remember(snippets) {
        listOf("All") + snippets.map { it.language.lowercase() }.distinct().sorted()
    }
    val filtered = remember(snippets, search, selectedLang) {
        snippets.filter { s ->
            (selectedLang == "All" || s.language.equals(selectedLang, ignoreCase = true)) &&
                (search.isBlank() || s.title.contains(search, true) || s.content.contains(search, true) || s.category.contains(search, true))
        }
    }

    if (showCreateDialog) {
        var title by remember { mutableStateOf("") }
        var lang by remember { mutableStateOf("kotlin") }
        var cat by remember { mutableStateOf("General") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Code Snippet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(lang, { lang = it }, label = { Text("Language") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(cat, { cat = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        body,
                        { body = it },
                        label = { Text("Code / Template") },
                        minLines = 4,
                        maxLines = 8,
                        textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank() && body.isNotBlank(),
                    onClick = {
                        onAddSnippet(CodeSnippet(title = title.trim(), language = lang.trim().ifEmpty { "txt" }, category = cat.trim().ifEmpty { "General" }, content = body))
                        showCreateDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }

    Scaffold(
        floatingActionButton = {
            if (activeTab == 0) {
                FloatingActionButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("add_snippet_fab")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add snippet")
                }
            }
        }
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad)) {
            PrimaryTabRow(selectedTabIndex = activeTab) {
                Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Snippets (${snippets.size})") }, icon = { Icon(Icons.Outlined.Code, null, Modifier.size(18.dp)) })
                Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Scratchpad (${scratchpads.size})") }, icon = { Icon(Icons.Outlined.EditNote, null, Modifier.size(18.dp)) })
            }

            if (activeTab == 0) {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Search snippets by title, category, or code...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("snippet_search_input")
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        languages.forEach { lang ->
                            FilterChip(
                                selected = selectedLang == lang,
                                onClick = { selectedLang = lang },
                                label = { Text(lang.uppercase()) }
                            )
                        }
                    }
                    if (filtered.isEmpty()) {
                        StudioEmptyState(
                            icon = Icons.Outlined.Code,
                            title = "No matching snippets",
                            subtitle = "Adjust your search or language filter, or save a new reusable snippet.",
                            actionLabel = "New Snippet",
                            onAction = { showCreateDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(filtered, key = { it.id }) { snip ->
                                GlassSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(snip.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    "${snip.language.uppercase()} • ${snip.category}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            IconButton(onClick = { copyToClipboard(snip.content, snip.title) }) {
                                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy snippet")
                                            }
                                            IconButton(onClick = { onDeleteSnippet(snip.id) }) {
                                                Icon(Icons.Outlined.Delete, contentDescription = "Delete snippet", tint = ext.danger)
                                            }
                                        }
                                        Surface(
                                            color = ext.codeSurface,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.borderSubtle, RoundedCornerShape(8.dp))
                                        ) {
                                            Text(
                                                text = snip.content.lines().take(8).joinToString("\n"),
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.sp,
                                                lineHeight = 16.sp,
                                                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp)
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                enabled = hasOpenFile,
                                                onClick = { onInsertIntoEditor(snip.content) }
                                            ) {
                                                Icon(Icons.AutoMirrored.Outlined.Input, null, Modifier.size(16.dp))
                                                Spacer(Modifier.size(6.dp))
                                                Text(if (hasOpenFile) "Insert in Editor" else "Open a File First")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val safeIndex = activePadIndex.coerceIn(0, (scratchpads.size - 1).coerceAtLeast(0))
                val current = scratchpads.getOrNull(safeIndex)
                Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        scratchpads.forEachIndexed { idx, padItem ->
                            FilterChip(
                                selected = idx == safeIndex,
                                onClick = { activePadIndex = idx },
                                label = { Text(padItem.title) }
                            )
                        }
                        OutlinedButton(onClick = { onAddScratchpadTab(); activePadIndex = scratchpads.size }) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Tab")
                        }
                    }
                    if (current != null) {
                        OutlinedTextField(
                            value = current.content,
                            onValueChange = { onUpdateScratchpad(current.copy(content = it, updatedAtMs = System.currentTimeMillis())) },
                            label = { Text("${current.title} (auto-saved locally)") },
                            textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 13.sp, lineHeight = 20.sp),
                            modifier = Modifier.fillMaxWidth().weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { copyToClipboard(current.content, current.title) }) {
                                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Copy All")
                            }
                            OutlinedButton(
                                enabled = current.content.isNotBlank(),
                                onClick = {
                                    onAddSnippet(
                                        CodeSnippet(
                                            title = current.title.ifBlank { "Scratchpad Snippet" },
                                            language = "txt",
                                            category = "Scratchpad",
                                            content = current.content
                                        )
                                    )
                                    activeTab = 0
                                },
                                modifier = Modifier.testTag("scratchpad_promote_snippet")
                            ) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Promote")
                            }
                            if (scratchpads.size > 1) {
                                TextButton(onClick = {
                                    onDeleteScratchpadTab(current.id)
                                    activePadIndex = 0
                                }) {
                                    Text("Close Tab", color = ext.danger)
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            val estTokens = (current.content.length / 4).coerceAtLeast(0)
                            Text(
                                "${current.content.lines().size}L • ${current.content.length}c • ~$estTokens tok",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}
