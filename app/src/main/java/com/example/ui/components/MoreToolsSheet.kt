package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.ThemeMode
import com.example.ui.theme.LocalAnvilColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreToolsSheet(
    isGitRepo: Boolean,
    themeMode: ThemeMode,
    highContrast: Boolean,
    providersCount: Int,
    terminalCount: Int,
    onOpenGit: () -> Unit,
    onOpenJournal: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenEnterprise: () -> Unit,
    onOpenSnippets: () -> Unit,
    onRunSelfTest: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenStream: () -> Unit = {},
    onOpenShortcuts: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleContrast: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Studio Tools & Consoles",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            SheetSectionHeader("Workspace & VCS")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SheetTile(
                    icon = Icons.Outlined.Code,
                    title = "Git Console",
                    subtitle = if (isGitRepo) "Branches, diff, stash" else "Init local Git",
                    testTag = "more_git",
                    onClick = { onDismiss(); onOpenGit() },
                    modifier = Modifier.weight(1f)
                )
                SheetTile(
                    icon = Icons.Outlined.History,
                    title = "Change Journal",
                    subtitle = "Atomic undo log",
                    testTag = "more_journal",
                    onClick = { onDismiss(); onOpenJournal() },
                    modifier = Modifier.weight(1f)
                )
            }
            SheetTile(
                icon = Icons.Outlined.Description,
                title = "ANVIL.md & Notes",
                subtitle = "Workspace prompt rules and persistent agent memory",
                testTag = "more_rules",
                onClick = { onDismiss(); onOpenRules() },
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider()
            SheetSectionHeader("Models & Insights")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SheetTile(
                    icon = Icons.Outlined.Hub,
                    title = "Providers",
                    subtitle = "$providersCount configured",
                    testTag = "more_providers",
                    onClick = { onDismiss(); onOpenProviders() },
                    modifier = Modifier.weight(1f)
                )
                SheetTile(
                    icon = Icons.Outlined.Analytics,
                    title = "Analytics",
                    subtitle = "Tokens & est. cost",
                    testTag = "more_analytics",
                    onClick = { onDismiss(); onOpenAnalytics() },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SheetTile(
                    icon = Icons.Outlined.Verified,
                    title = "Enterprise Hub",
                    subtitle = "112 tools & CI",
                    testTag = "more_enterprise",
                    onClick = { onDismiss(); onOpenEnterprise() },
                    modifier = Modifier.weight(1f)
                )
                SheetTile(
                    icon = Icons.Outlined.Description,
                    title = "Snippets",
                    subtitle = "Library & pads",
                    testTag = "more_snippets",
                    onClick = { onDismiss(); onOpenSnippets() },
                    modifier = Modifier.weight(1f)
                )
            }
            SheetTile(
                icon = Icons.Outlined.Verified,
                title = "4-Adapter Loopback Self-Test",
                subtitle = "Offline test for OpenAI Chat, Responses, Anthropic & Gemini",
                testTag = "more_selftest",
                onClick = { onDismiss(); onRunSelfTest() },
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider()
            SheetSectionHeader("Utilities")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SheetTile(
                    icon = Icons.Outlined.Terminal,
                    title = "Agent Stream",
                    subtitle = "Live steps & FS",
                    testTag = "more_agent_stream",
                    onClick = { onDismiss(); onOpenStream() },
                    modifier = Modifier.weight(1f)
                )
                SheetTile(
                    icon = Icons.Outlined.Terminal,
                    title = "Terminal",
                    subtitle = if (terminalCount > 0) "$terminalCount run(s)" else "Sandboxed shell",
                    testTag = "more_terminal",
                    onClick = { onDismiss(); onOpenTerminal() },
                    modifier = Modifier.weight(1f)
                )
            }
            SheetTile(
                icon = Icons.Outlined.Keyboard,
                title = "Keyboard Shortcuts",
                subtitle = "Hardware key bindings and quick navigation",
                testTag = "more_shortcuts",
                onClick = { onDismiss(); onOpenShortcuts() },
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider()
            SheetSectionHeader("Preferences")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SheetTile(
                    icon = Icons.Outlined.Palette,
                    title = "Theme: ${themeMode.displayName}",
                    subtitle = "Tap to switch",
                    testTag = "more_theme_toggle",
                    onClick = onToggleTheme,
                    modifier = Modifier.weight(1f)
                )
                SheetTile(
                    icon = Icons.Outlined.Contrast,
                    title = "High Contrast",
                    subtitle = if (highContrast) "Enabled" else "Off",
                    testTag = "more_contrast_toggle",
                    onClick = onToggleContrast,
                    modifier = Modifier.weight(1f)
                )
            }
            SheetTile(
                icon = Icons.Outlined.Settings,
                title = "Settings & Safety",
                subtitle = "Approvals, sandbox allowlist, pricing rates, export",
                testTag = "more_settings",
                onClick = { onDismiss(); onOpenSettings() },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SheetSectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun SheetTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
