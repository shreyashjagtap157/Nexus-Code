package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.model.GlassThemeConfig
import com.example.core.model.ThemeMode
import com.example.core.model.UiStylePreset
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.parseHexColorOrNull
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Interactive Spatial Glassmorphic Theme Studio dialog with live layered blur preview,
 * obsidian tint controls, custom hairline accent pickers, and HSV hue slider.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassThemeDialog(
    initialThemeMode: ThemeMode,
    initialStylePreset: UiStylePreset,
    initialConfig: GlassThemeConfig,
    onApply: (ThemeMode, UiStylePreset, GlassThemeConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var draftMode by remember { mutableStateOf(initialThemeMode) }
    var draftPreset by remember { mutableStateOf(initialStylePreset) }
    var draft by remember { mutableStateOf(initialConfig.normalized()) }
    var tintHexInput by remember { mutableStateOf(initialConfig.normalized().obsidianTintHex) }
    var hairlineHexInput by remember { mutableStateOf(initialConfig.normalized().hairlineAccentHex.orEmpty()) }
    var hueValue by remember { mutableFloatStateOf(extractHue(initialConfig.hairlineAccentHex) ?: 199f) }

    val tintColor = parseHexColorOrNull(draft.obsidianTintHex) ?: Color(0xFF0B1224)
    val hairlineColor = parseHexColorOrNull(draft.hairlineAccentHex) ?: MaterialTheme.colorScheme.primary
    val tintHexInvalid = tintHexInput.isNotBlank() && GlassThemeConfig.normalizeHexColor(tintHexInput) == null
    val hairlineHexInvalid = hairlineHexInput.isNotBlank() && GlassThemeConfig.normalizeHexColor(hairlineHexInput) == null
    val supportsNativeBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val previewCorner = when (draftPreset) {
        UiStylePreset.OBSIDIAN_GLASS -> 18.dp
        UiStylePreset.SWISS_MONO -> 4.dp
        UiStylePreset.EXPRESSIVE_FLUID -> 24.dp
        UiStylePreset.TACTICAL_HUD -> 8.dp
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 760.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(
                    width = draft.hairlineWidthDp.dp,
                    color = hairlineColor.copy(alpha = (draft.hairlineOpacity / 100f).coerceIn(0.2f, 1f)),
                    shape = RoundedCornerShape(24.dp)
                ),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = hairlineColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Spatial Glass Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Tune frosted blur, obsidian tint & hairlines",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("glass_dialog_close")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close theme studio")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Live layered spatial preview
                    SpatialGlassLivePreview(
                        draftMode = draftMode,
                        draftPreset = draftPreset,
                        config = draft,
                        tintColor = tintColor,
                        hairlineColor = hairlineColor,
                        cornerDp = previewCorner.value,
                        supportsNativeBlur = supportsNativeBlur
                    )

                    // Theme mode & Style preset
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionLabel("Base Mode & Style")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = draftMode == mode,
                                    onClick = { draftMode = mode },
                                    label = { Text(mode.displayName) },
                                    modifier = Modifier.testTag("glass_mode_${mode.name.lowercase(Locale.ROOT)}")
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            UiStylePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = draftPreset == preset,
                                    onClick = { draftPreset = preset },
                                    label = { Text(preset.displayName) },
                                    modifier = Modifier.testTag("glass_preset_${preset.name.lowercase(Locale.ROOT)}")
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Blur Intensity
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LabeledSliderHeader(
                            title = "Blur Intensity",
                            valueText = if (draft.blurIntensityDp == 0) "Off" else "${draft.blurIntensityDp} dp"
                        )
                        Slider(
                            value = draft.blurIntensityDp.toFloat(),
                            onValueChange = { draft = draft.copy(blurIntensityDp = it.roundToInt().coerceIn(0, 32)) },
                            valueRange = 0f..32f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_blur_slider")
                        )
                        Text(
                            text = if (supportsNativeBlur) {
                                "Real-time GPU Gaussian blur applied to backdrop layers only; code text stays razor sharp."
                            } else {
                                "Android 11 and below: blur uses translucent alpha layering fallback."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Obsidian Tint Controls
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel("Obsidian Tint")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            GlassThemeConfig.obsidianTintPresets.forEach { (label, hex) ->
                                val swatchColor = parseHexColorOrNull(hex) ?: Color(0xFF0B1224)
                                val selected = draft.obsidianTintHex.equals(hex, ignoreCase = true)
                                ColorSwatchButton(
                                    color = swatchColor,
                                    label = "$label tint ($hex)",
                                    selected = selected,
                                    checkTint = Color.White,
                                    onClick = {
                                        draft = draft.copy(obsidianTintHex = hex)
                                        tintHexInput = hex
                                    },
                                    testTag = "glass_tint_swatch_${label.lowercase(Locale.ROOT)}"
                                )
                            }
                        }
                        OutlinedTextField(
                            value = tintHexInput,
                            onValueChange = { raw ->
                                tintHexInput = raw.take(9)
                                GlassThemeConfig.normalizeHexColor(raw)?.let { normalized ->
                                    draft = draft.copy(obsidianTintHex = normalized)
                                }
                            },
                            label = { Text("Custom Obsidian Hex") },
                            placeholder = { Text("#0B1224") },
                            isError = tintHexInvalid,
                            supportingText = if (tintHexInvalid) {
                                { Text("Enter #RGB or #RRGGBB") }
                            } else null,
                            singleLine = true,
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(tintColor)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_tint_hex_input")
                        )
                        LabeledSliderHeader(
                            title = "Tint Opacity",
                            valueText = "${draft.obsidianTintOpacity}%"
                        )
                        Slider(
                            value = draft.obsidianTintOpacity.toFloat(),
                            onValueChange = { draft = draft.copy(obsidianTintOpacity = it.roundToInt().coerceIn(35, 98)) },
                            valueRange = 35f..98f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_tint_opacity_slider")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Hairline Accent Color Picker
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel("Hairline Accent & Border")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = draft.hairlineAccentHex == null,
                                onClick = {
                                    draft = draft.copy(hairlineAccentHex = null)
                                    hairlineHexInput = ""
                                },
                                label = { Text("Auto") },
                                modifier = Modifier.testTag("glass_hairline_auto")
                            )
                            GlassThemeConfig.hairlineAccentPresets.forEach { (label, hex) ->
                                val swatchColor = parseHexColorOrNull(hex) ?: MaterialTheme.colorScheme.primary
                                val selected = draft.hairlineAccentHex.equals(hex, ignoreCase = true)
                                val darkCheck = label == "Ice" || label == "Amber" || label == "Matrix"
                                ColorSwatchButton(
                                    color = swatchColor,
                                    label = "$label hairline accent ($hex)",
                                    selected = selected,
                                    checkTint = if (darkCheck) Color(0xFF0F172A) else Color.White,
                                    onClick = {
                                        draft = draft.copy(hairlineAccentHex = hex)
                                        hairlineHexInput = hex
                                        extractHue(hex)?.let { hueValue = it }
                                    },
                                    testTag = "glass_hairline_swatch_${label.lowercase(Locale.ROOT)}"
                                )
                            }
                        }

                        // Continuous HSV hue spectrum bar + slider
                        Text(
                            text = "Fine-Tune Accent Hue",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.hsv(0f, 0.78f, 0.96f),
                                            Color.hsv(60f, 0.78f, 0.96f),
                                            Color.hsv(120f, 0.78f, 0.96f),
                                            Color.hsv(180f, 0.78f, 0.96f),
                                            Color.hsv(240f, 0.78f, 0.96f),
                                            Color.hsv(300f, 0.78f, 0.96f),
                                            Color.hsv(360f, 0.78f, 0.96f)
                                        )
                                    )
                                )
                        )
                        Slider(
                            value = hueValue,
                            onValueChange = { newHue ->
                                hueValue = newHue
                                val hex = colorToHex(Color.hsv(newHue, 0.74f, 0.96f))
                                draft = draft.copy(hairlineAccentHex = hex)
                                hairlineHexInput = hex
                            },
                            valueRange = 0f..360f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_hue_slider")
                        )

                        OutlinedTextField(
                            value = hairlineHexInput,
                            onValueChange = { raw ->
                                hairlineHexInput = raw.take(9)
                                if (raw.isBlank()) {
                                    draft = draft.copy(hairlineAccentHex = null)
                                } else {
                                    GlassThemeConfig.normalizeHexColor(raw)?.let { normalized ->
                                        draft = draft.copy(hairlineAccentHex = normalized)
                                        extractHue(normalized)?.let { hueValue = it }
                                    }
                                }
                            },
                            label = { Text("Custom Hairline Hex (blank = Auto)") },
                            placeholder = { Text("#38BDF8") },
                            isError = hairlineHexInvalid,
                            supportingText = if (hairlineHexInvalid) {
                                { Text("Enter #RGB, #RRGGBB, or leave blank for Auto") }
                            } else null,
                            singleLine = true,
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(hairlineColor)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_hairline_hex_input")
                        )

                        LabeledSliderHeader(
                            title = "Hairline Intensity",
                            valueText = "${draft.hairlineOpacity}%"
                        )
                        Slider(
                            value = draft.hairlineOpacity.toFloat(),
                            onValueChange = { draft = draft.copy(hairlineOpacity = it.roundToInt().coerceIn(10, 100)) },
                            valueRange = 10f..100f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_hairline_opacity_slider")
                        )

                        LabeledSliderHeader(
                            title = "Border Width",
                            valueText = String.format(Locale.US, "%.1f dp", draft.hairlineWidthDp)
                        )
                        Slider(
                            value = draft.hairlineWidthDp,
                            onValueChange = {
                                val snapped = (it * 2f).roundToInt() / 2f
                                draft = draft.copy(hairlineWidthDp = snapped.coerceIn(0.5f, 2.5f))
                            },
                            valueRange = 0.5f..2.5f,
                            steps = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_hairline_width_slider")
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Footer actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = {
                            val defaults = GlassThemeConfig.Default
                            draft = defaults
                            draftPreset = UiStylePreset.OBSIDIAN_GLASS
                            draftMode = ThemeMode.DARK
                            tintHexInput = defaults.obsidianTintHex
                            hairlineHexInput = ""
                            hueValue = 199f
                        },
                        modifier = Modifier.testTag("glass_dialog_reset")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("glass_dialog_cancel")
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onApply(draftMode, draftPreset, draft.normalized())
                            onDismiss()
                        },
                        enabled = !tintHexInvalid && !hairlineHexInvalid,
                        modifier = Modifier.testTag("glass_dialog_apply")
                    ) {
                        Text("Apply")
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialGlassLivePreview(
    draftMode: ThemeMode,
    draftPreset: UiStylePreset,
    config: GlassThemeConfig,
    tintColor: Color,
    hairlineColor: Color,
    cornerDp: Float,
    supportsNativeBlur: Boolean
) {
    val isDarkPreview = draftMode != ThemeMode.LIGHT
    val cardShape = RoundedCornerShape(cornerDp.dp)
    val backdropColor = if (isDarkPreview) lerp(tintColor, Color.Black, 0.45f) else Color(0xFFE2E8F0)
    val textPrimary = if (isDarkPreview) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val textMuted = if (isDarkPreview) Color(0xFF94A3B8) else Color(0xFF475569)
    val glassFill = if (isDarkPreview) {
        tintColor.copy(alpha = config.obsidianTintOpacity / 100f)
    } else {
        Color.White.copy(alpha = (config.obsidianTintOpacity / 100f).coerceIn(0.68f, 0.96f))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(backdropColor)
    ) {
        // Vivid spatial orbs behind the frosted surface so blur changes are immediately visible
        val orbModifier = if (supportsNativeBlur && config.blurIntensityDp > 0) {
            Modifier.blur(config.blurIntensityDp.dp)
        } else {
            Modifier
        }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(orbModifier)
        ) {
            drawCircle(
                color = hairlineColor.copy(alpha = if (isDarkPreview) 0.72f else 0.45f),
                radius = size.minDimension * 0.62f,
                center = Offset(size.width * 0.2f, size.height * 0.25f)
            )
            drawCircle(
                color = Color(0xFF7C3AED).copy(alpha = if (isDarkPreview) 0.62f else 0.35f),
                radius = size.minDimension * 0.56f,
                center = Offset(size.width * 0.85f, size.height * 0.78f)
            )
            drawCircle(
                color = Color(0xFF10B981).copy(alpha = if (isDarkPreview) 0.48f else 0.28f),
                radius = size.minDimension * 0.40f,
                center = Offset(size.width * 0.62f, size.height * 0.16f)
            )
        }

        // Foreground frosted mini-IDE panel
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
                .clip(cardShape)
                .background(glassFill)
                .border(
                    width = config.hairlineWidthDp.dp,
                    color = hairlineColor.copy(alpha = (config.hairlineOpacity / 100f).coerceIn(0.10f, 1f)),
                    shape = cardShape
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${draftPreset.displayName} • Live",
                        style = MaterialTheme.typography.labelLarge,
                        color = hairlineColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${config.blurIntensityDp}dp • ${config.obsidianTintOpacity}%",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = textMuted
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "fun spatialCard(tint = \"${config.obsidianTintHex}\") {",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "    hairline(${String.format(Locale.US, "%.1f", config.hairlineWidthDp)}dp, alpha = ${config.hairlineOpacity}%)",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = hairlineColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun LabeledSliderHeader(title: String, valueText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = valueText,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun ColorSwatchButton(
    color: Color,
    label: String,
    selected: Boolean,
    checkTint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    // 48.dp outer touch target wrapping crisp 32.dp circular swatch
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(color)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private fun colorToHex(color: Color): String {
    val rgb = color.toArgb() and 0x00FFFFFF
    return String.format(Locale.US, "#%06X", rgb)
}

private fun extractHue(hex: String?): Float? {
    val color = parseHexColorOrNull(hex) ?: return null
    val r = color.red
    val g = color.green
    val b = color.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    if (delta < 0.0001f) return 0f
    val rawHue = when (max) {
        r -> 60f * (((g - b) / delta) % 6f)
        g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    return if (rawHue < 0f) rawHue + 360f else rawHue
}
