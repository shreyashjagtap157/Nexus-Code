package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.enterprise.AstSymbol
import com.example.enterprise.AstSymbolIndexer
import com.example.enterprise.SymbolKind
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun WorkspaceSymbolSearchDialog(
    workspaceRoot: File?,
    onSelectSymbol: (filePath: String, line: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    var query by remember { mutableStateOf("") }
    var selectedKind by remember { mutableStateOf<SymbolKind?>(null) }
    var symbols by remember { mutableStateOf<List<AstSymbol>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(workspaceRoot) {
        isLoading = true
        val list = withContext(Dispatchers.IO) {
            if (workspaceRoot != null && workspaceRoot.exists()) {
                AstSymbolIndexer.indexWorkspace(workspaceRoot).symbols
            } else {
                emptyList()
            }
        }
        symbols = list
        isLoading = false
    }

    val kinds = listOf(
        null to "All",
        SymbolKind.FUNCTION to "Functions",
        SymbolKind.CLASS to "Classes",
        SymbolKind.INTERFACE to "Interfaces",
        SymbolKind.VARIABLE to "Variables",
        SymbolKind.ENUM to "Enums"
    )

    val filtered = remember(symbols, query, selectedKind) {
        val q = query.trim().lowercase()
        symbols.filter { sym ->
            val matchesKind = selectedKind == null || sym.kind == selectedKind
            val matchesQuery = q.isEmpty() ||
                sym.name.lowercase().contains(q) ||
                sym.filePath.lowercase().contains(q) ||
                (sym.inferredType?.lowercase()?.contains(q) == true) ||
                isFuzzySubsequence(q, sym.name.lowercase())
            matchesKind && matchesQuery
        }.sortedWith(
            compareByDescending<AstSymbol> { sym ->
                val nameL = sym.name.lowercase()
                when {
                    nameL == query.trim().lowercase() -> 100
                    nameL.startsWith(query.trim().lowercase()) -> 80
                    nameL.contains(query.trim().lowercase()) -> 60
                    else -> 40
                }
            }.thenBy { it.filePath }.thenBy { it.startLine }
        ).take(150)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 600.dp)
                .border(1.dp, ext.borderSubtle, RoundedCornerShape(18.dp))
                .testTag("symbol_search_dialog")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Workspace Symbol Search",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            "Ctrl+T",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close symbol search")
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search functions, classes, variables across project…") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("symbol_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    kinds.forEach { (kind, label) ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    if (isLoading) {
                        item {
                            Text(
                                "Indexing workspace symbols…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        items(filtered, key = { "${it.filePath}_${it.kind}_${it.name}_${it.startLine}" }) { sym ->
                            val (kindLabel, kindColor) = when (sym.kind) {
                                SymbolKind.CLASS -> "CLS" to MaterialTheme.colorScheme.primary
                                SymbolKind.INTERFACE -> "INT" to ext.reasoning
                                SymbolKind.OBJECT -> "OBJ" to ext.warning
                                SymbolKind.ENUM -> "ENM" to ext.warning
                                SymbolKind.FUNCTION -> "FUN" to ext.success
                                SymbolKind.IMPORT -> "IMP" to MaterialTheme.colorScheme.onSurfaceVariant
                                SymbolKind.VARIABLE -> "VAR" to MaterialTheme.colorScheme.secondary
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onDismiss()
                                        onSelectSymbol(sym.filePath, sym.startLine)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("symbol_item_${sym.name}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = kindColor.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = kindLabel,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = kindColor,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sym.name + if (sym.kind == SymbolKind.FUNCTION) "(${sym.parameterCount})" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${sym.filePath}:${sym.startLine}" + (sym.inferredType?.let { " • $it" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (sym.complexity > 1) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "CC${sym.complexity}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (!isLoading && filtered.isEmpty()) {
                            item {
                                Text(
                                    "No symbols matching \"$query\".",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
