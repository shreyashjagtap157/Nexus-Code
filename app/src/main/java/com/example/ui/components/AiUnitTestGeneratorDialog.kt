package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.agent.AiUnitTestGeneratorEngine
import com.example.core.agent.GeneratedTestSuite
import com.example.core.agent.KotlinClassCandidate
import com.example.core.agent.TestFrameworkOption
import com.example.core.model.ProviderProfile
import com.example.core.provider.ProviderRouter
import com.example.ui.syntax.SyntaxHighlighter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiUnitTestGeneratorDialog(
    initialCode: String,
    initialFilePath: String,
    workspaceKotlinFiles: List<String> = emptyList(),
    onLoadWorkspaceFile: (suspend (String) -> String?)? = null,
    activeProvider: ProviderProfile?,
    providerRouter: ProviderRouter?,
    apiKeyLookup: suspend (String) -> String,
    onStageTestFile: (relativePath: String, content: String, rationale: String) -> Unit,
    onCreateTestFile: (relativePath: String, content: String) -> Unit,
    onSaveSnippet: ((title: String, code: String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val scope = rememberCoroutineScope()
    val copyToClipboard = rememberCopyToClipboard()

    var activeFilePath by remember(initialFilePath) { mutableStateOf(initialFilePath.ifBlank { "Source.kt" }) }
    var sourceCode by remember(initialCode) { mutableStateOf(initialCode) }
    val detectedClasses = remember(sourceCode, activeFilePath) {
        AiUnitTestGeneratorEngine.extractKotlinClasses(sourceCode, activeFilePath)
    }
    var selectedClassIndex by remember(detectedClasses) { mutableIntStateOf(if (detectedClasses.isNotEmpty()) 0 else -1) }
    var selectedFramework by remember { mutableStateOf(TestFrameworkOption.JUNIT4_FAKES) }
    var includeEdgeCases by remember { mutableStateOf(true) }
    var includeMockBuilders by remember { mutableStateOf(true) }
    var customInstructions by remember { mutableStateOf("") }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var generatedSuite by remember { mutableStateOf<GeneratedTestSuite?>(null) }
    var targetTestPath by remember { mutableStateOf("") }
    var resultTab by remember { mutableIntStateOf(0) } // 0=Test Suite, 1=Mock Data, 2=Covered Cases

    LaunchedEffect(generatedSuite) {
        generatedSuite?.let { suite ->
            targetTestPath = suite.targetTestPath
        }
    }

    val selectedClass: KotlinClassCandidate? = detectedClasses.getOrNull(selectedClassIndex)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ObsidianGlassDialogSurface(
            maxHeight = 760.dp,
            cornerRadius = 22.dp,
            modifier = Modifier.testTag("ai_unit_test_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Science,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Unit Test & Mock Generator",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Target: $activeFilePath • ${activeProvider?.displayName ?: "No Provider"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("ai_unit_test_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close unit test generator")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (workspaceKotlinFiles.isNotEmpty() && onLoadWorkspaceFile != null) {
                        Text("Workspace Kotlin Class File", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            workspaceKotlinFiles.take(16).forEach { relPath ->
                                FilterChip(
                                    selected = relPath == activeFilePath,
                                    onClick = {
                                        scope.launch {
                                            val loaded = withContext(Dispatchers.IO) { onLoadWorkspaceFile(relPath) }
                                            if (loaded != null) {
                                                activeFilePath = relPath
                                                sourceCode = loaded
                                                generatedSuite = null
                                            }
                                        }
                                    },
                                    label = { Text(relPath.substringAfterLast('/'), style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("ai_unit_test_file_${relPath.substringAfterLast('/')}")
                                )
                            }
                        }
                    }

                    if (detectedClasses.isNotEmpty()) {
                        Text(
                            text = "Select Kotlin Class (${detectedClasses.size} found)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            detectedClasses.forEachIndexed { idx, cls ->
                                FilterChip(
                                    selected = selectedClassIndex == idx,
                                    onClick = { selectedClassIndex = idx },
                                    label = {
                                        Text("${cls.name} (${cls.methodNames.size} fn)", style = MaterialTheme.typography.labelSmall)
                                    },
                                    modifier = Modifier.testTag("ai_unit_test_class_${cls.name}")
                                )
                            }
                            FilterChip(
                                selected = selectedClassIndex == -1,
                                onClick = { selectedClassIndex = -1 },
                                label = { Text("Entire File", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("ai_unit_test_class_all")
                            )
                        }
                    }

                    Text("Test Framework & Mocking Strategy", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TestFrameworkOption.entries.forEach { fw ->
                            FilterChip(
                                selected = selectedFramework == fw,
                                onClick = { selectedFramework = fw },
                                label = { Text(fw.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("ai_unit_test_fw_${fw.name}")
                            )
                        }
                    }
                    Text(
                        text = selectedFramework.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = includeMockBuilders,
                            onClick = { includeMockBuilders = !includeMockBuilders },
                            leadingIcon = { Icon(Icons.Outlined.DataObject, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Mock Data & Fixtures") },
                            modifier = Modifier.testTag("ai_unit_test_toggle_mocks")
                        )
                        FilterChip(
                            selected = includeEdgeCases,
                            onClick = { includeEdgeCases = !includeEdgeCases },
                            leadingIcon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Edge & Error Cases") },
                            modifier = Modifier.testTag("ai_unit_test_toggle_edges")
                        )
                    }

                    OutlinedTextField(
                        value = sourceCode,
                        onValueChange = { sourceCode = it },
                        label = { Text("Kotlin Class / Source Code") },
                        placeholder = { Text("Open a Kotlin file or paste class code to generate JUnit tests…") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .testTag("ai_unit_test_source_input")
                    )

                    OutlinedTextField(
                        value = customInstructions,
                        onValueChange = { customInstructions = it },
                        label = { Text("Additional Instructions (Optional)") },
                        placeholder = { Text("e.g., Focus on concurrency edge cases and repository fakes") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_unit_test_instructions")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        errorMessage?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.danger,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Button(
                            enabled = !isLoading && sourceCode.isNotBlank() && activeProvider != null && providerRouter != null,
                            onClick = {
                                val prov = activeProvider ?: return@Button
                                val router = providerRouter ?: return@Button
                                isLoading = true
                                errorMessage = null
                                scope.launch {
                                    val key = withContext(Dispatchers.IO) { apiKeyLookup(prov.id) }
                                    AiUnitTestGeneratorEngine.generateUnitTests(
                                        router = router,
                                        provider = prov,
                                        apiKey = key,
                                        sourceCode = sourceCode,
                                        filePath = activeFilePath,
                                        selectedClass = selectedClass,
                                        framework = selectedFramework,
                                        includeEdgeCases = includeEdgeCases,
                                        includeMockBuilders = includeMockBuilders,
                                        customInstructions = customInstructions
                                    ).fold(
                                        onSuccess = { suite ->
                                            generatedSuite = suite
                                            resultTab = 0
                                            isLoading = false
                                        },
                                        onFailure = { t ->
                                            errorMessage = t.message ?: "Unit test generation failed"
                                            isLoading = false
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.testTag("ai_unit_test_generate_btn")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Generating Suite…")
                            } else {
                                Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Generate JUnit Suite & Mocks")
                            }
                        }
                    }

                    generatedSuite?.let { suite ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${suite.testClassName} • ${suite.coveredCases.size.coerceAtLeast(1)} scenario(s) • ${suite.usage.totalTokens} tok",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = suite.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedTextField(
                            value = targetTestPath,
                            onValueChange = { targetTestPath = it },
                            label = { Text("Target Test File Path") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_unit_test_target_path")
                        )

                        PrimaryTabRow(selectedTabIndex = resultTab) {
                            Tab(
                                selected = resultTab == 0,
                                onClick = { resultTab = 0 },
                                text = { Text("Test Suite") }
                            )
                            Tab(
                                selected = resultTab == 1,
                                onClick = { resultTab = 1 },
                                text = { Text("Mock Data") }
                            )
                            Tab(
                                selected = resultTab == 2,
                                onClick = { resultTab = 2 },
                                text = { Text("Cases (${suite.coveredCases.size})") }
                            )
                        }

                        val activePreviewCode = when (resultTab) {
                            1 -> suite.mockDataCode.ifBlank { "// Mock helpers are included inline inside ${suite.testClassName}.kt" }
                            else -> suite.testCode
                        }
                        if (resultTab == 2) {
                            Surface(
                                color = ext.codeSurface,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 100.dp, max = 210.dp)
                                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(10.dp))
                            ) {
                                if (suite.coveredCases.isEmpty()) {
                                    Text(
                                        text = "See full test methods inside the Test Suite tab.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        items(suite.coveredCases) { c ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    Icons.Outlined.CheckCircle,
                                                    contentDescription = null,
                                                    tint = ext.success,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = c,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val highlighted = remember(activePreviewCode, ext.isDark) {
                                SyntaxHighlighter.highlight(activePreviewCode, SyntaxHighlighter.Language.KOTLIN, ext.isDark)
                            }
                            Surface(
                                color = ext.codeSurface,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .border(1.dp, ext.borderSubtle, RoundedCornerShape(10.dp))
                            ) {
                                LazyColumn(
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    item {
                                        Text(
                                            text = highlighted,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TextButton(
                                onClick = {
                                    val clipPayload = if (resultTab == 1 && suite.mockDataCode.isNotBlank()) suite.mockDataCode else suite.testCode
                                    copyToClipboard(clipPayload, suite.testClassName)
                                },
                                modifier = Modifier.testTag("ai_unit_test_copy_btn")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy")
                            }
                            if (onSaveSnippet != null) {
                                TextButton(
                                    onClick = { onSaveSnippet(suite.testClassName, suite.testCode) },
                                    modifier = Modifier.testTag("ai_unit_test_snippet_btn")
                                ) {
                                    Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Snippet")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val dest = targetTestPath.trim().ifBlank { suite.targetTestPath }
                                    onStageTestFile(dest, suite.testCode, suite.summary)
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("ai_unit_test_stage_btn")
                            ) {
                                Icon(Icons.Outlined.RateReview, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Stage Review")
                            }
                            Button(
                                onClick = {
                                    val dest = targetTestPath.trim().ifBlank { suite.targetTestPath }
                                    onCreateTestFile(dest, suite.testCode)
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("ai_unit_test_create_btn")
                            ) {
                                Icon(Icons.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Create File")
                            }
                        }
                    }
                }
            }
        }
    }
}
