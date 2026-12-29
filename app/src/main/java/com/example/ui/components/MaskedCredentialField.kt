package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.storage.VaultLogic
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors

@Composable
fun MaskedCredentialField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    providerHint: String = "",
    allowOptionalLocal: Boolean = false,
    showEncryptionHint: Boolean = true,
    enabled: Boolean = true,
    fieldTestTag: String? = null,
    pasteTestTag: String? = null
) {
    val ext = LocalAnvilColors.current
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    var revealSecret by remember { mutableStateOf(false) }

    val assessment = remember(value.text, providerHint, allowOptionalLocal) {
        VaultLogic.assessCredentialFormat(
            rawSecret = value.text,
            providerHint = providerHint,
            allowOptionalLocal = allowOptionalLocal
        )
    }
    val fingerprint = remember(value.text) {
        if (value.text.isBlank()) "" else VaultLogic.maskApiKey(value.text)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            label = { Text(label) },
            placeholder = placeholder?.let { p -> { Text(p) } },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 13.sp
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done
            ),
            visualTransformation = if (revealSecret) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation('•')
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = if (value.text.isNotBlank()) ext.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (value.text.isNotEmpty() && enabled) {
                        IconButton(onClick = { onValueChange(TextFieldValue("")) }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Clear credential",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = { revealSecret = !revealSecret }) {
                        Icon(
                            imageVector = if (revealSecret) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (revealSecret) "Mask credential" else "Reveal credential",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        enabled = enabled,
                        onClick = {
                            readClipboardTextCompat(clipboardManager, context)?.let { pasted ->
                                onValueChange(insertClipboardIntoField(value, pasted))
                            }
                        },
                        modifier = if (pasteTestTag != null) Modifier.testTag(pasteTestTag) else Modifier
                    ) {
                        Icon(
                            Icons.Outlined.ContentPaste,
                            contentDescription = "Paste credential from clipboard",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .pasteKeyHandler(clipboardManager, context, { value }) { onValueChange(it) }
                .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
        )

        if (showEncryptionHint || value.text.isNotBlank() || assessment.warning != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val badgeColor = when {
                    assessment.warning != null -> ext.warning
                    value.text.isNotBlank() -> ext.success
                    else -> MaterialTheme.colorScheme.primary
                }
                Surface(
                    color = badgeColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.border(0.5.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                ) {
                    Text(
                        text = if (value.text.isBlank()) "AES-256-GCM" else assessment.detectedFamily,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (fingerprint.isNotBlank()) {
                    Text(
                        text = "$fingerprint (${value.text.trim().length}ch)",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                } else if (showEncryptionHint) {
                    Text(
                        text = "Keystore-sealed; masked by default",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            assessment.warning?.let { warn ->
                Text(
                    text = warn,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = ext.warning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.warning.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}
