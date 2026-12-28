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
import androidx.compose.material.icons.outlined.History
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
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

@Composable
fun QuickOpenPaletteDialog(
    actions: List<CommandAction>,
    recentFilePaths: List<String>,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("All") }

    val filters = listOf("All", "Files", "Symbols", "Commands", "Workspaces", "Providers")

    val filtered = remember(query, activeFilter, actions, recentFilePaths) {
        val q = query.trim().lowercase()
        val byCategory = actions.filter { action ->
            when (activeFilter) {
                "All" -> true
                "Files" -> action.category == "File"
                "Symbols" -> action.category == "Symbol"
                "Workspaces" -> action.category == "Workspace"
                "Providers" -> action.category == "Provider" || action.category == "Providers"
                else -> action.category !in setOf("File", "Symbol", "Workspace", "Provider", "Providers")
            }
        }
        val ranked: List<Pair<CommandAction, String?>> = if (q.isEmpty()) {
            byCategory.sortedByDescending { act ->
                if (act.category == "File" && act.subtitle in recentFilePaths) {
                    100 - recentFilePaths.indexOf(act.subtitle)
                } else 0
            }.map { it to null }
        } else {
            byCategory.mapNotNull { act ->
                val titleL = act.title.lowercase()
                val subL = act.subtitle.lowercase()
                val catL = act.category.lowercase()
                val (score, badge) = when {
                    titleL == q -> 100 to "EXACT"
                    titleL.startsWith(q) -> 80 to "PREFIX"
                    titleL.contains(q) -> 60 to "MATCH"
                    subL.contains(q) -> 40 to "PATH"
                    catL.contains(q) -> 20 to "GROUP"
                    isFuzzySubsequence(q, titleL) -> 30 to "FUZZY"
                    else -> return@mapNotNull null
                }
                val recentBonus = if (act.category == "File" && act.subtitle in recentFilePaths) 15 else 0
                Triple(act, score + recentBonus, badge)
            }.sortedByDescending { it.second }.map { it.first to it.third }
        }
        ranked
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
                .heightIn(max = 580.dp)
                .border(1.dp, ext.borderSubtle, RoundedCornerShape(18.dp))
                .testTag("quick_open_dialog")
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Quick Open",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            "Ctrl+K",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close quick open")
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search files, symbols, commands, workspaces…") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_open_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filters.forEach { f ->
                        FilterChip(
                            selected = activeFilter == f,
                            onClick = { activeFilter = f },
                            label = { Text(f) }
                        )
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    items(filtered, key = { it.first.id }) { (action, matchBadge) ->
                        val isRecent = action.category == "File" && action.subtitle in recentFilePaths
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onDismiss()
                                    action.onExecute()
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("quick_item_${action.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isRecent) Icons.Outlined.History else action.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    action.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    buildString {
                                        append(if (isRecent) "Recent" else action.category)
                                        if (action.subtitle.isNotBlank()) append(" • ${action.subtitle}")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (matchBadge != null) {
                                Surface(
                                    color = when (matchBadge) {
                                        "EXACT" -> ext.successContainer
                                        "PREFIX" -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = matchBadge,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when (matchBadge) {
                                            "EXACT" -> ext.success
                                            "PREFIX" -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                            }
                            if (action.shortcut.isNotBlank()) {
                                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                                    Text(
                                        action.shortcut,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "No matches for \"$query\" in $activeFilter.",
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

internal fun isFuzzySubsequence(query: String, target: String): Boolean {
    if (query.isEmpty()) return true
    var qi = 0
    val qLower = query.lowercase()
    for (ch in target) {
        if (ch.lowercaseChar() == qLower[qi]) {
            qi++
            if (qi == qLower.length) return true
        }
    }
    return false
}
