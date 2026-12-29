package com.example.ui.components

import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.core.agent.AiCodeRefactorEngine
import com.example.core.agent.AiRefactorResponse
import com.example.core.agent.RefactorWizardGoal
import com.example.core.model.ProviderProfile
import com.example.core.provider.ProviderRouter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiCodeRefactorWizardDialog(
    initialCode: String,
    filePath: String,
    activeProvider: ProviderProfile?,
    providerRouter: ProviderRouter?,
    apiKeyLookup: suspend (String) -> String,
    onApplyRefactor: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalAnvilColors.current
    val scope = rememberCoroutineScope()
    var codeSnippet by remember(initialCode) { mutableStateOf(initialCode) }
    var selectedGoal by remember { mutableStateOf(RefactorWizardGoal.IDIOMATIC_KOTLIN) }
    var customInstructions by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<AiRefactorResponse?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ObsidianGlassDialogSurface(
            maxHeight = 680.dp,
            cornerRadius = 20.dp,
            modifier = Modifier.testTag("ai_refactor_wizard_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "AI Code Refactoring Wizard",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "File: $filePath • Provider: ${activeProvider?.displayName ?: "None"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close refactor wizard")
                    }
                }

                // Refactoring Goal Selection
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Select Refactoring Goal", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RefactorWizardGoal.entries.forEach { goal ->
                            FilterChip(
                                selected = selectedGoal == goal,
                                onClick = { selectedGoal = goal },
                                label = { Text(goal.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("ai_refactor_goal_${goal.name}")
                            )
                        }
                    }
                    Text(
                        selectedGoal.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Code Input / Preview
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Target Code Block", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = codeSnippet,
                        onValueChange = { codeSnippet = it },
                        placeholder = { Text("Paste or select code block to refactor…") },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .testTag("ai_refactor_input_code")
                    )
                }

                if (selectedGoal == RefactorWizardGoal.CUSTOM) {
                    OutlinedTextField(
                        value = customInstructions,
                        onValueChange = { customInstructions = it },
                        placeholder = { Text("Enter custom refactoring instructions…") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    errorMessage?.let { err ->
                        Text(
                            err,
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.danger,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Button(
                        enabled = !isLoading && codeSnippet.isNotBlank() && activeProvider != null && providerRouter != null,
                        onClick = {
                            val prov = activeProvider ?: return@Button
                            val router = providerRouter ?: return@Button
                            isLoading = true
                            errorMessage = null
                            scope.launch {
                                val apiKey = withContext(Dispatchers.IO) { apiKeyLookup(prov.id) }
                                AiCodeRefactorEngine.refactorCodeBlock(
                                    router = router,
                                    provider = prov,
                                    apiKey = apiKey,
                                    codeSnippet = codeSnippet,
                                    goal = selectedGoal,
                                    customInstructions = customInstructions
                                ).fold(
                                    onSuccess = { res ->
                                        result = res
                                        isLoading = false
                                    },
                                    onFailure = { t ->
                                        errorMessage = t.message ?: "Refactoring failed"
                                        isLoading = false
                                    }
                                )
                            }
                        },
                        modifier = Modifier.testTag("ai_refactor_generate_btn")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Refactoring…")
                        } else {
                            Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generate AI Refactor")
                        }
                    }
                }

                // Refactored Results View
                result?.let { res ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Refactored Code Result", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Surface(
                            color = ext.codeSurface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .border(1.dp, ext.borderSubtle, RoundedCornerShape(10.dp))
                        ) {
                            LazyColumn(modifier = Modifier.padding(10.dp)) {
                                item {
                                    Text(
                                        text = res.refactoredCode,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        Text(
                            "Explanation: ${res.explanation}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onDismiss() },
                                modifier = Modifier.testTag("ai_refactor_cancel_btn")
                            ) {
                                Text("Dismiss")
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    onApplyRefactor(res.refactoredCode)
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("ai_refactor_apply_btn")
                            ) {
                                Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Apply to Editor")
                            }
                        }
                    }
                }
            }
        }
    }
}
