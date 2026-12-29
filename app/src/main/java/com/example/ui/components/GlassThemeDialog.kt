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
import androidx.compose.runtime.mutableIntStateOf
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
 * Interactive Nexus Code Theme Studio dialog with live glassmorphic + ambient glow preview,
 * glassmorphism intensity controls, ambient glow accent customizer, hairline border picker,
 * and editor & UI custom font scaling.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassThemeDialog(
    initialThemeMode: ThemeMode,
    initialStylePreset: UiStylePreset,
    initialConfig: GlassThemeConfig,
    initialEditorFontSizeSp: Int = 13,
    initialFontScalePercent: Int = 100,
    onApply: (ThemeMode, UiStylePreset, GlassThemeConfig, Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var draftMode by remember { mutableStateOf(initialThemeMode) }
    var draftPreset by remember { mutableStateOf(initialStylePreset) }
    var draft by remember { mutableStateOf(initialConfig.normalized()) }
    var tintHexInput by remember { mutableStateOf(initialConfig.normalized().obsidianTintHex) }
    var hairlineHexInput by remember { mutableStateOf(initialConfig.normalized().hairlineAccentHex.orEmpty()) }
    var glowHexInput by remember { mutableStateOf(initialConfig.normalized().ambientGlowHex.orEmpty()) }
    var hueValue by remember { mutableFloatStateOf(extractHue(initialConfig.hairlineAccentHex) ?: 199f) }
    var glowHueValue by remember { mutableFloatStateOf(extractHue(initialConfig.ambientGlowHex) ?: 199f) }
    var draftEditorFontSp by remember { mutableIntStateOf(initialEditorFontSizeSp.coerceIn(10, 24)) }
    var draftUiScalePercent by remember { mutableIntStateOf(initialFontScalePercent.coerceIn(85, 130)) }

    val tintColor = parseHexColorOrNull(draft.obsidianTintHex) ?: Color(0xFF0B1224)
    val hairlineColor = parseHexColorOrNull(draft.hairlineAccentHex) ?: MaterialTheme.colorScheme.primary
    val glowColor = parseHexColorOrNull(draft.ambientGlowHex) ?: hairlineColor
    val tintHexInvalid = tintHexInput.isNotBlank() && GlassThemeConfig.normalizeHexColor(tintHexInput) == null
    val hairlineHexInvalid = hairlineHexInput.isNotBlank() && GlassThemeConfig.normalizeHexColor(hairlineHexInput) == null
    val glowHexInvalid = glowHexInput.isNotBlank() && GlassThemeConfig.normalizeHexColor(glowHexInput) == null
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
                .heightIn(max = 780.dp)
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
                        tint = glowColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Nexus Code Theme Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Glassmorphism, ambient glow & editor font scaling",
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
                    // Live layered spatial + editor font preview
                    SpatialGlassLivePreview(
                        draftMode = draftMode,
                        draftPreset = draftPreset,
                        config = draft,
                        tintColor = tintColor,
                        hairlineColor = hairlineColor,
                        glowColor = glowColor,
                        editorFontSp = draftEditorFontSp,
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

                    // Glassmorphism Intensity (Blur + Surface Tint Opacity)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionLabel("Glassmorphism Intensity")
                        LabeledSliderHeader(
                            title = "Backdrop Blur",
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
                        LabeledSliderHeader(
                            title = "Glass Tint Opacity",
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
                        Text(
                            text = if (supportsNativeBlur) {
                                "GPU Gaussian blur and frosted surface opacity apply to backdrops while keeping code crisp."
                            } else {
                                "Android 11 and below: blur uses translucent alpha layering fallback."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Ambient Glow Accents
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel("Ambient Glow Accents")
                        LabeledSliderHeader(
                            title = "Glow Intensity",
                            valueText = if (draft.ambientGlowIntensity == 0) "Off" else "${draft.ambientGlowIntensity}%"
                        )
                        Slider(
                            value = draft.ambientGlowIntensity.toFloat(),
                            onValueChange = {
                                draft = draft.copy(ambientGlowIntensity = it.roundToInt().coerceIn(0, 100))
                            },
                            valueRange = 0f..100f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_ambient_glow_slider")
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = draft.ambientGlowHex == null,
                                onClick = {
                                    draft = draft.copy(ambientGlowHex = null)
                                    glowHexInput = ""
                                },
                                label = { Text("Auto") },
                                modifier = Modifier.testTag("glass_glow_auto")
                            )
                            GlassThemeConfig.ambientGlowPresets.forEach { (label, hex) ->
                                val swatchColor = parseHexColorOrNull(hex) ?: MaterialTheme.colorScheme.primary
                                val selected = draft.ambientGlowHex.equals(hex, ignoreCase = true)
                                val darkCheck = label == "Solar"
                                ColorSwatchButton(
                                    color = swatchColor,
                                    label = "$label ambient glow ($hex)",
                                    selected = selected,
                                    checkTint = if (darkCheck) Color(0xFF0F172A) else Color.White,
                                    onClick = {
                                        draft = draft.copy(ambientGlowHex = hex)
                                        glowHexInput = hex
                                        extractHue(hex)?.let { glowHueValue = it }
                                    },
                                    testTag = "glass_glow_swatch_${label.lowercase(Locale.ROOT).replace(" ", "_")}"
                                )
                            }
                        }

                        HueSpectrumBar()
                        Slider(
                            value = glowHueValue,
                            onValueChange = { newHue ->
                                glowHueValue = newHue
                                val hex = colorToHex(Color.hsv(newHue, 0.80f, 0.98f))
                                draft = draft.copy(ambientGlowHex = hex)
                                glowHexInput = hex
                            },
                            valueRange = 0f..360f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_glow_hue_slider")
                        )
                        OutlinedTextField(
                            value = glowHexInput,
                            onValueChange = { raw ->
                                glowHexInput = raw.take(9)
                                if (raw.isBlank()) {
                                    draft = draft.copy(ambientGlowHex = null)
                                } else {
                                    GlassThemeConfig.normalizeHexColor(raw)?.let { normalized ->
                                        draft = draft.copy(ambientGlowHex = normalized)
                                        extractHue(normalized)?.let { glowHueValue = it }
                                    }
                                }
                            },
                            label = { Text("Custom Ambient Glow Hex (blank = Auto)") },
                            placeholder = { Text("#38BDF8") },
                            isError = glowHexInvalid,
                            supportingText = if (glowHexInvalid) {
                                { Text("Enter #RGB, #RRGGBB, or leave blank for Auto") }
                            } else null,
                            singleLine = true,
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(glowColor)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_glow_hex_input")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Nexus Code Editor & UI Custom Font Scaling
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel("Nexus Code Editor Font Scaling")
                        val editorScalePct = ((draftEditorFontSp / 13f) * 100f).roundToInt()
                        LabeledSliderHeader(
                            title = "Editor Code Size",
                            valueText = "${draftEditorFontSp} sp ($editorScalePct%)"
                        )
                        Slider(
                            value = draftEditorFontSp.toFloat(),
                            onValueChange = { draftEditorFontSp = it.roundToInt().coerceIn(10, 24) },
                            valueRange = 10f..24f,
                            steps = 13,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_editor_font_slider")
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(11 to "Compact", 13 to "Default", 15 to "Comfort", 18 to "Large", 21 to "XL")
                                .forEach { (spVal, label) ->
                                    FilterChip(
                                        selected = draftEditorFontSp == spVal,
                                        onClick = { draftEditorFontSp = spVal },
                                        label = { Text("$label (${spVal}sp)") },
                                        modifier = Modifier.testTag("glass_editor_font_preset_$spVal")
                                    )
                                }
                        }

                        LabeledSliderHeader(
                            title = "Workspace UI Scale",
                            valueText = "$draftUiScalePercent%"
                        )
                        Slider(
                            value = draftUiScalePercent.toFloat(),
                            onValueChange = { draftUiScalePercent = it.roundToInt().coerceIn(85, 130) },
                            valueRange = 85f..130f,
                            steps = 8,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glass_ui_font_scale_slider")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Obsidian Tint Controls
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel("Obsidian Surface Tint")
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

                        Text(
                            text = "Fine-Tune Accent Hue",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HueSpectrumBar()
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
                            glowHexInput = ""
                            hueValue = 199f
                            glowHueValue = 199f
                            draftEditorFontSp = 13
                            draftUiScalePercent = 100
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
                            onApply(
                                draftMode,
                                draftPreset,
                                draft.normalized(),
                                draftEditorFontSp.coerceIn(10, 24),
                                draftUiScalePercent.coerceIn(85, 130)
                            )
                            onDismiss()
                        },
                        enabled = !tintHexInvalid && !hairlineHexInvalid && !glowHexInvalid,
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
private fun HueSpectrumBar() {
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
}

@Composable
private fun SpatialGlassLivePreview(
    draftMode: ThemeMode,
    draftPreset: UiStylePreset,
    config: GlassThemeConfig,
    tintColor: Color,
    hairlineColor: Color,
    glowColor: Color,
    editorFontSp: Int,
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
    val glowFactor = (config.ambientGlowIntensity / 100f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(164.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(backdropColor)
    ) {
        // Vivid spatial orbs + ambient glow behind the frosted surface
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
            val topOrbAlpha = ((if (isDarkPreview) 0.85f else 0.50f) * (0.25f + 0.75f * glowFactor)).coerceIn(0.05f, 0.92f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowColor.copy(alpha = topOrbAlpha), Color.Transparent),
                    center = Offset(size.width * 0.22f, size.height * 0.25f),
                    radius = size.minDimension * (0.52f + 0.35f * glowFactor)
                ),
                radius = size.minDimension * (0.52f + 0.35f * glowFactor),
                center = Offset(size.width * 0.22f, size.height * 0.25f)
            )
            drawCircle(
                color = hairlineColor.copy(alpha = if (isDarkPreview) 0.52f else 0.32f),
                radius = size.minDimension * 0.46f,
                center = Offset(size.width * 0.86f, size.height * 0.78f)
            )
            drawCircle(
                color = glowColor.copy(alpha = ((if (isDarkPreview) 0.62f else 0.34f) * glowFactor).coerceIn(0f, 0.72f)),
                radius = size.minDimension * 0.44f,
                center = Offset(size.width * 0.68f, size.height * 0.16f)
            )
        }

        // Foreground frosted mini Nexus Code editor panel
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
                .clip(cardShape)
                .background(glassFill)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            glowColor.copy(alpha = (0.16f * glowFactor).coerceIn(0f, 0.20f)),
                            Color.Transparent,
                            Color.Transparent
                        )
                    )
                )
                .border(
                    width = config.hairlineWidthDp.dp,
                    color = hairlineColor.copy(alpha = (config.hairlineOpacity / 100f).coerceIn(0.10f, 1f)),
                    shape = cardShape
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${draftPreset.displayName} • Nexus Editor",
                        style = MaterialTheme.typography.labelLarge,
                        color = hairlineColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${config.blurIntensityDp}dp • Glow ${config.ambientGlowIntensity}% • ${editorFontSp}sp",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = textMuted
                    )
                }
                val previewCodeSize = editorFontSp.coerceIn(10, 22).sp
                val previewLineHeight = (editorFontSp.coerceIn(10, 22) * 1.32f).sp
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "fun nexusStudio(glow = ${config.ambientGlowIntensity}%) {",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = previewCodeSize,
                        lineHeight = previewLineHeight,
                        color = textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "    editorFont = ${editorFontSp}.sp",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = previewCodeSize,
                        lineHeight = previewLineHeight,
                        color = glowColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = previewCodeSize,
                        lineHeight = previewLineHeight,
                        color = textPrimary,
                        maxLines = 1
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
    // 48.dp outer touch target wrapping crisp 34.dp circular swatch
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
