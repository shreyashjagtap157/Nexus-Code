package com.example.ui.components

import android.content.ClipData
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import com.example.core.model.UiStylePreset
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAnvilColors
import com.example.ui.theme.LocalGlassThemeConfig
import com.example.ui.theme.LocalUiStylePreset
import com.example.ui.theme.parseHexColorOrNull
import com.example.ui.theme.resolveAmbientGlowColor
import com.example.ui.theme.resolveObsidianTintColor
import kotlinx.coroutines.launch

/**
 * Modern suspend-safe LocalClipboard helper replacing deprecated LocalClipboardManager.
 */
@Composable
fun rememberCopyToClipboard(): (String, String) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    return { text, label ->
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text)))
        }
    }
}

/**
 * Full-viewport Spatial Obsidian backdrop with deep translucent tonal void and gentle
 * breathing ambient glow orbs so frosted glass panels visibly refract depth behind them.
 */
@Composable
fun ObsidianSpatialBackdrop(
    highContrast: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val ext = LocalAnvilColors.current
    val preset = LocalUiStylePreset.current
    val glass = LocalGlassThemeConfig.current

    if (highContrast || preset == UiStylePreset.SWISS_MONO) {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.background)) {
            content()
        }
        return
    }

    val tintBase = glass.resolveObsidianTintColor(Color(0xFF070C18))
    val primaryGlow = glass.resolveAmbientGlowColor(
        parseHexColorOrNull(glass.hairlineAccentHex) ?: MaterialTheme.colorScheme.primary
    )
    val secondaryGlow = MaterialTheme.colorScheme.tertiary
    val glowFactor = (glass.ambientGlowIntensity / 100f).coerceIn(0f, 1f)
    val transition = rememberInfiniteTransition(label = "obsidian_ambient_drift")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambient_orb_drift"
    )

    Box(modifier = modifier) {
        val baseBrush = if (ext.isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    lerp(tintBase, Color.Black, 0.42f),
                    lerp(tintBase, MaterialTheme.colorScheme.background, 0.55f),
                    lerp(tintBase, Color.Black, 0.52f)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    lerp(MaterialTheme.colorScheme.background, primaryGlow, 0.05f),
                    MaterialTheme.colorScheme.background,
                    lerp(MaterialTheme.colorScheme.background, secondaryGlow, 0.04f)
                )
            )
        }

        val orbBlurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && glass.blurIntensityDp > 0) {
            Modifier.blur((glass.blurIntensityDp * 1.15f).coerceAtLeast(8f).dp)
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .matchParentSize()
                .background(baseBrush)
        )

        if (glowFactor > 0.01f) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .then(orbBlurMod)
            ) {
                val topAlpha = ((if (ext.isDark) 0.24f else 0.14f) * glowFactor).coerceIn(0f, 0.30f)
                val bottomAlpha = ((if (ext.isDark) 0.16f else 0.10f) * glowFactor).coerceIn(0f, 0.22f)
                val topCenter = Offset(
                    x = size.width * (0.78f + 0.08f * drift),
                    y = size.height * (0.12f + 0.05f * drift)
                )
                val topRadius = size.maxDimension * (0.48f + 0.12f * glowFactor)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryGlow.copy(alpha = topAlpha),
                            primaryGlow.copy(alpha = topAlpha * 0.38f),
                            Color.Transparent
                        ),
                        center = topCenter,
                        radius = topRadius
                    ),
                    center = topCenter,
                    radius = topRadius
                )

                val bottomCenter = Offset(
                    x = size.width * (0.18f - 0.06f * drift),
                    y = size.height * (0.82f - 0.06f * drift)
                )
                val bottomRadius = size.maxDimension * (0.44f + 0.10f * glowFactor)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            secondaryGlow.copy(alpha = bottomAlpha),
                            secondaryGlow.copy(alpha = bottomAlpha * 0.32f),
                            Color.Transparent
                        ),
                        center = bottomCenter,
                        radius = bottomRadius
                    ),
                    center = bottomCenter,
                    radius = bottomRadius
                )
            }
        }

        content()
    }
}

/**
 * Unified Style-Preset-aware Card surface (Obsidian Glass / Swiss Mono / Expressive Fluid / Tactical HUD)
 * with multi-layer translucent frost, directional specular rim, and subtle ambient edge glow.
 */
@Composable
fun GlassSurfaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accentBorder: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalAnvilColors.current
    val preset = LocalUiStylePreset.current
    val glass = LocalGlassThemeConfig.current
    val tintBase = glass.resolveObsidianTintColor(MaterialTheme.colorScheme.surfaceContainer)
    val customHairline = parseHexColorOrNull(glass.hairlineAccentHex)
    val hairlineAlpha = (glass.hairlineOpacity / 100f).coerceIn(0.10f, 1.0f)
    val tintAlpha = (glass.obsidianTintOpacity / 100f).coerceIn(0.35f, 0.98f)
    val corner = when (preset) {
        UiStylePreset.OBSIDIAN_GLASS -> 16.dp
        UiStylePreset.SWISS_MONO -> 4.dp
        UiStylePreset.EXPRESSIVE_FLUID -> 24.dp
        UiStylePreset.TACTICAL_HUD -> 8.dp
    }
    val borderWidth = if (preset == UiStylePreset.SWISS_MONO) {
        glass.hairlineWidthDp.coerceAtMost(1.5f).dp
    } else {
        glass.hairlineWidthDp.dp
    }
    val strokeColor = accentBorder ?: customHairline?.copy(alpha = hairlineAlpha) ?: when (preset) {
        UiStylePreset.OBSIDIAN_GLASS -> ext.borderSubtle.copy(alpha = hairlineAlpha)
        UiStylePreset.SWISS_MONO -> MaterialTheme.colorScheme.onSurface.copy(alpha = (hairlineAlpha * 0.45f).coerceIn(0.14f, 0.7f))
        UiStylePreset.EXPRESSIVE_FLUID -> MaterialTheme.colorScheme.primary.copy(alpha = (hairlineAlpha * 0.65f).coerceIn(0.16f, 0.85f))
        UiStylePreset.TACTICAL_HUD -> MaterialTheme.colorScheme.primary.copy(alpha = hairlineAlpha)
    }
    val containerColor = if (ext.isDark) {
        when (preset) {
            UiStylePreset.OBSIDIAN_GLASS -> tintBase.copy(alpha = (tintAlpha * 0.86f).coerceIn(0.34f, 0.92f))
            UiStylePreset.SWISS_MONO -> lerp(MaterialTheme.colorScheme.surface, tintBase, 0.25f)
            UiStylePreset.EXPRESSIVE_FLUID -> lerp(MaterialTheme.colorScheme.surfaceContainerHigh, tintBase, 0.48f).copy(alpha = (tintAlpha * 0.88f).coerceIn(0.38f, 0.94f))
            UiStylePreset.TACTICAL_HUD -> tintBase.copy(alpha = (tintAlpha + 0.04f).coerceAtMost(0.96f))
        }
    } else {
        when (preset) {
            UiStylePreset.SWISS_MONO -> MaterialTheme.colorScheme.surface
            else -> lerp(Color.White, tintBase, 0.04f).copy(alpha = (tintAlpha + 0.04f).coerceIn(0.70f, 0.96f))
        }
    }
    val shape = RoundedCornerShape(corner)
    val glowBase = glass.resolveAmbientGlowColor(accentBorder ?: customHairline ?: MaterialTheme.colorScheme.primary)
    val glowStrength = (glass.ambientGlowIntensity / 100f).coerceIn(0f, 1f)

    val outerGlowMod = if (preset != UiStylePreset.SWISS_MONO && glowStrength > 0.02f) {
        Modifier.drawBehind {
            val haloAlpha = ((if (ext.isDark) 0.14f else 0.09f) * glowStrength).coerceIn(0f, 0.18f)
            val cornerPx = corner.toPx()
            drawIntoCanvas { canvas ->
                val paint = Paint().apply {
                    asFrameworkPaint().apply {
                        isAntiAlias = true
                        color = android.graphics.Color.TRANSPARENT
                        setShadowLayer(
                            (14.dp.toPx() * (0.4f + 0.6f * glowStrength)),
                            0f,
                            2.dp.toPx(),
                            glowBase.copy(alpha = haloAlpha).toArgb()
                        )
                    }
                }
                canvas.drawRoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    radiusX = cornerPx,
                    radiusY = cornerPx,
                    paint = paint
                )
            }
        }
    } else {
        Modifier
    }

    val specularBrush = if (preset != UiStylePreset.SWISS_MONO) {
        val rimHighlight = lerp(strokeColor, Color.White, if (ext.isDark) 0.28f else 0.55f)
            .copy(alpha = (hairlineAlpha * (0.75f + 0.25f * glowStrength)).coerceIn(0.18f, 0.95f))
        val rimGlowTail = lerp(strokeColor, glowBase, 0.42f)
            .copy(alpha = (hairlineAlpha * 0.52f).coerceIn(0.10f, 0.72f))
        Brush.linearGradient(colors = listOf(rimHighlight, strokeColor, rimGlowTail))
    } else {
        Brush.linearGradient(colors = listOf(strokeColor, strokeColor))
    }

    val baseMod = modifier
        .then(outerGlowMod)
        .clip(shape)
        .border(borderWidth, specularBrush, shape)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

    Surface(color = Color.Transparent, shape = shape, modifier = baseMod) {
        Box {
            // Background-only frosted glass layer so foreground text stays razor sharp
            val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                glass.blurIntensityDp > 0 &&
                preset != UiStylePreset.SWISS_MONO
            ) {
                Modifier.blur((glass.blurIntensityDp * 0.65f).dp)
            } else {
                Modifier
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(blurModifier)
                    .background(containerColor)
            ) {
                if (preset != UiStylePreset.SWISS_MONO) {
                    val topSpecularAlpha = if (ext.isDark) 0.07f else 0.36f
                    val sheenAlpha = ((if (ext.isDark) 0.14f else 0.09f) * glowStrength).coerceIn(0f, 0.22f)
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = topSpecularAlpha),
                                        Color.Transparent,
                                        tintBase.copy(alpha = if (ext.isDark) 0.12f else 0.03f)
                                    )
                                )
                            )
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        glowBase.copy(alpha = sheenAlpha),
                                        Color.Transparent,
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
            }
            Column(modifier = Modifier.padding(14.dp), content = content)
        }
    }
}

/**
 * Spatial Obsidian frosted glass surface for modal dialogs and floating overlays.
 */
@Composable
fun ObsidianGlassDialogSurface(
    modifier: Modifier = Modifier,
    maxHeight: Dp = 740.dp,
    cornerRadius: Dp = 22.dp,
    content: @Composable () -> Unit
) {
    val ext = LocalAnvilColors.current
    val preset = LocalUiStylePreset.current
    val glass = LocalGlassThemeConfig.current
    val tintBase = glass.resolveObsidianTintColor(MaterialTheme.colorScheme.surfaceContainerHigh)
    val customHairline = parseHexColorOrNull(glass.hairlineAccentHex)
    val glowColor = glass.resolveAmbientGlowColor(customHairline ?: MaterialTheme.colorScheme.primary)
    val glowStrength = (glass.ambientGlowIntensity / 100f).coerceIn(0f, 1f)
    val hairlineAlpha = (glass.hairlineOpacity / 100f).coerceIn(0.15f, 1.0f)
    val shape = RoundedCornerShape(cornerRadius)

    val stroke = customHairline?.copy(alpha = hairlineAlpha) ?: ext.borderSubtle.copy(alpha = hairlineAlpha)
    val rimBrush = if (preset != UiStylePreset.SWISS_MONO) {
        Brush.linearGradient(
            colors = listOf(
                lerp(stroke, Color.White, if (ext.isDark) 0.30f else 0.50f),
                lerp(stroke, glowColor, 0.35f),
                stroke.copy(alpha = 0.45f)
            )
        )
    } else {
        Brush.linearGradient(listOf(stroke, stroke))
    }

    val fillColor = if (ext.isDark) {
        lerp(tintBase, MaterialTheme.colorScheme.surfaceContainerHigh, 0.32f)
            .copy(alpha = (glass.obsidianTintOpacity / 100f).coerceIn(0.76f, 0.96f))
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
    }

    Surface(
        color = Color.Transparent,
        shape = shape,
        tonalElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth(0.94f)
            .heightIn(max = maxHeight)
            .then(
                if (preset != UiStylePreset.SWISS_MONO && glowStrength > 0.02f) {
                    Modifier.drawBehind {
                        val haloAlpha = ((if (ext.isDark) 0.22f else 0.12f) * glowStrength).coerceIn(0f, 0.28f)
                        val rPx = cornerRadius.toPx()
                        drawIntoCanvas { canvas ->
                            val paint = Paint().apply {
                                asFrameworkPaint().apply {
                                    isAntiAlias = true
                                    color = android.graphics.Color.TRANSPARENT
                                    setShadowLayer(
                                        18.dp.toPx(),
                                        0f,
                                        4.dp.toPx(),
                                        glowColor.copy(alpha = haloAlpha).toArgb()
                                    )
                                }
                            }
                            canvas.drawRoundRect(0f, 0f, size.width, size.height, rPx, rPx, paint)
                        }
                    }
                } else Modifier
            )
            .clip(shape)
            .border(glass.hairlineWidthDp.dp, rimBrush, shape)
    ) {
        Box {
            val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                glass.blurIntensityDp > 0 &&
                preset != UiStylePreset.SWISS_MONO
            ) {
                Modifier.blur((glass.blurIntensityDp * 0.7f).dp)
            } else Modifier
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(blurMod)
                    .background(fillColor)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                glowColor.copy(alpha = (0.12f * glowStrength).coerceIn(0f, 0.18f)),
                                Color.Transparent,
                                tintBase.copy(alpha = if (ext.isDark) 0.14f else 0.02f)
                            )
                        )
                    )
            )
            content()
        }
    }
}

/**
 * Ambient radial-gradient + Swiss micro-grid hero container for Home cockpit.
 */
@Composable
fun AmbientHeroBanner(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalAnvilColors.current
    val primary = MaterialTheme.colorScheme.primary
    val preset = LocalUiStylePreset.current
    val glass = LocalGlassThemeConfig.current
    val tintBase = glass.resolveObsidianTintColor(Color(0xFF0B1224))
    val customHairline = parseHexColorOrNull(glass.hairlineAccentHex)
    val hairlineAlpha = (glass.hairlineOpacity / 100f).coerceIn(0.10f, 1.0f)
    val tintAlpha = (glass.obsidianTintOpacity / 100f).coerceIn(0.35f, 0.98f)
    val corner = when (preset) {
        UiStylePreset.SWISS_MONO -> 6.dp
        UiStylePreset.TACTICAL_HUD -> 10.dp
        UiStylePreset.EXPRESSIVE_FLUID -> 26.dp
        UiStylePreset.OBSIDIAN_GLASS -> 20.dp
    }
    val shape = RoundedCornerShape(corner)
    val borderColor = customHairline?.copy(alpha = hairlineAlpha) ?: if (preset == UiStylePreset.SWISS_MONO) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = (hairlineAlpha * 0.45f).coerceIn(0.14f, 0.7f))
    } else {
        primary.copy(alpha = hairlineAlpha)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .border(glass.hairlineWidthDp.dp, borderColor, shape)
    ) {
        val orbBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && glass.blurIntensityDp > 0) {
            Modifier.blur(glass.blurIntensityDp.dp)
        } else {
            Modifier
        }
        // Blurred ambient orb + tint base layer (never blurs foreground text or micro-grid)
        Canvas(modifier = Modifier.matchParentSize().then(orbBlur)) {
            val edgeTint = lerp(tintBase, primary, 0.10f)
            drawRect(
                brush = Brush.linearGradient(
                    colors = if (ext.isDark) {
                        listOf(
                            edgeTint.copy(alpha = tintAlpha),
                            tintBase.copy(alpha = tintAlpha),
                            lerp(tintBase, Color.Black, 0.18f).copy(alpha = tintAlpha)
                        )
                    } else {
                        listOf(primary.copy(alpha = 0.14f), Color(0xFFFFFFFF), primary.copy(alpha = 0.06f))
                    }
                )
            )
            if (preset != UiStylePreset.SWISS_MONO && glass.ambientGlowIntensity > 0) {
                val glowColor = glass.resolveAmbientGlowColor(customHairline ?: primary)
                val glowFactor = (glass.ambientGlowIntensity / 100f).coerceIn(0f, 1f)
                val peakAlpha = (if (ext.isDark) 0.48f else 0.28f) * glowFactor
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = peakAlpha), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.18f),
                        radius = size.width * (0.42f + 0.26f * glowFactor)
                    ),
                    center = Offset(size.width * 0.88f, size.height * 0.18f),
                    radius = size.width * (0.42f + 0.26f * glowFactor)
                )
            }
        }
        // Crisp unblurred architectural micro-grid
        Canvas(modifier = Modifier.matchParentSize()) {
            val step = 28.dp.toPx()
            val gridColor = if (ext.isDark) Color.White.copy(alpha = 0.045f) else Color.Black.copy(alpha = 0.035f)
            var x = 0f
            while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
        }
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

data class PillNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
    val badgeCount: Int = 0
)

/**
 * Adaptive Floating Translucent Pill Bottom Navigation Bar with spring-animated indicator
 * and safe gesture-bar insets.
 */
@Composable
fun FloatingPillNavBar(
    items: List<PillNavItem>,
    selectedRoute: String,
    onSelect: (PillNavItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val preset = LocalUiStylePreset.current
    val glass = LocalGlassThemeConfig.current
    val tintBase = glass.resolveObsidianTintColor(MaterialTheme.colorScheme.surfaceContainerHigh)
    val customHairline = parseHexColorOrNull(glass.hairlineAccentHex)
    val hairlineAlpha = (glass.hairlineOpacity / 100f).coerceIn(0.15f, 1.0f)
    val outerShape = RoundedCornerShape(
        when (preset) {
            UiStylePreset.SWISS_MONO -> 8.dp
            UiStylePreset.TACTICAL_HUD -> 12.dp
            else -> 28.dp
        }
    )
    val bgColor = if (ext.isDark) {
        lerp(tintBase, MaterialTheme.colorScheme.surfaceContainerHigh, 0.25f)
            .copy(alpha = (glass.obsidianTintOpacity / 100f).coerceIn(0.62f, 0.94f))
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
    }
    val glowColor = glass.resolveAmbientGlowColor(customHairline ?: MaterialTheme.colorScheme.primary)
    val glowStrength = (glass.ambientGlowIntensity / 100f).coerceIn(0f, 1f)
    val strokeColor = customHairline?.copy(alpha = hairlineAlpha) ?: if (preset == UiStylePreset.TACTICAL_HUD) {
        MaterialTheme.colorScheme.primary.copy(alpha = hairlineAlpha)
    } else {
        ext.borderSubtle.copy(alpha = hairlineAlpha)
    }
    val rimBrush = if (preset != UiStylePreset.SWISS_MONO) {
        Brush.linearGradient(
            colors = listOf(
                lerp(strokeColor, Color.White, if (ext.isDark) 0.25f else 0.45f),
                lerp(strokeColor, glowColor, 0.35f),
                strokeColor.copy(alpha = 0.45f)
            )
        )
    } else {
        Brush.linearGradient(listOf(strokeColor, strokeColor))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color.Transparent,
            shape = outerShape,
            shadowElevation = if (preset == UiStylePreset.SWISS_MONO) 0.dp else 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (preset != UiStylePreset.SWISS_MONO && glowStrength > 0.02f) {
                        Modifier.drawBehind {
                            val haloAlpha = ((if (ext.isDark) 0.18f else 0.10f) * glowStrength).coerceIn(0f, 0.22f)
                            val radiusPx = 28.dp.toPx()
                            drawIntoCanvas { canvas ->
                                val paint = Paint().apply {
                                    asFrameworkPaint().apply {
                                        isAntiAlias = true
                                        color = android.graphics.Color.TRANSPARENT
                                        setShadowLayer(16.dp.toPx(), 0f, 3.dp.toPx(), glowColor.copy(alpha = haloAlpha).toArgb())
                                    }
                                }
                                canvas.drawRoundRect(0f, 0f, size.width, size.height, radiusPx, radiusPx, paint)
                            }
                        }
                    } else Modifier
                )
                .clip(outerShape)
                .border(glass.hairlineWidthDp.dp, rimBrush, outerShape)
        ) {
            Box {
                val pillBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    glass.blurIntensityDp > 0 &&
                    preset != UiStylePreset.SWISS_MONO
                ) {
                    Modifier.blur((glass.blurIntensityDp * 0.6f).dp)
                } else Modifier
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(pillBlur)
                        .background(bgColor)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (ext.isDark) 0.06f else 0.30f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEach { item ->
                        val selected = selectedRoute == item.route
                        val padH by animateDpAsState(
                            targetValue = if (selected) 14.dp else 8.dp,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "pill_pad"
                        )
                        val activeBg = if (selected) {
                            lerp(MaterialTheme.colorScheme.primaryContainer, glowColor, 0.25f)
                                .copy(alpha = if (ext.isDark) 0.78f else 0.88f)
                        } else Color.Transparent
                        val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(22.dp))
                                .background(activeBg)
                                .then(
                                    if (selected && preset != UiStylePreset.SWISS_MONO && glowStrength > 0.02f) {
                                        Modifier.border(
                                            width = 0.75.dp,
                                            color = glowColor.copy(alpha = 0.35f * glowStrength),
                                            shape = RoundedCornerShape(22.dp)
                                        )
                                    } else Modifier
                                )
                                .clickable { onSelect(item) }
                                .padding(horizontal = padH, vertical = 8.dp)
                                .testTag(item.testTag),
                            contentAlignment = Alignment.Center
                        ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (item.badgeCount > 0) {
                                BadgedBox(badge = { Badge { Text("${item.badgeCount}") } }) {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                        tint = tint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label,
                                    tint = tint,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shimmer skeleton placeholder while loading workspace files, RAG indexes, or Git diffs.
 */
@Composable
fun ShimmerSkeletonBlock(
    modifier: Modifier = Modifier,
    heightDp: Int = 56
) {
    val ext = LocalAnvilColors.current
    val transition = rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer_x"
    )
    val base = if (ext.isDark) Color(0xFF162032) else Color(0xFFE2E8F0)
    val highlight = if (ext.isDark) Color(0xFF24344D) else Color(0xFFF8FAFC)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(base, highlight, base),
                    start = Offset(shift, 0f),
                    end = Offset(shift + 260f, 80f)
                )
            )
    )
}

/**
 * Polished empty state with radial icon halo and optional primary action.
 */
@Composable
fun StudioEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(primary.copy(alpha = 0.14f))
                .border(1.dp, primary.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = primary, modifier = Modifier.size(30.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/**
 * Compact live streaming telemetry HUD strip for TaskScreen.
 */
@Composable
fun StreamingTelemetryHud(
    elapsedMs: Long,
    tokenCount: Int,
    tokensPerSec: Float,
    isStreaming: Boolean,
    ttftMs: Long? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val pulseTransition = rememberInfiniteTransition(label = "hud_pulse")
    val alpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "dot_alpha"
    )
    Surface(
        color = ext.codeSurface,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background((if (isStreaming) ext.success else MaterialTheme.colorScheme.primary).copy(alpha = if (isStreaming) alpha else 1f))
                )
                Text(
                    if (isStreaming) "LIVE" else "READY",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isStreaming) ext.success else MaterialTheme.colorScheme.primary
                )
            }
            if (ttftMs != null && ttftMs > 0L) {
                Text(
                    "TTFT ${ttftMs}ms",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = ext.warning
                )
            }
            Text(
                "${"%.1f".format(elapsedMs / 1000f)}s",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "$tokenCount tok",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "${"%.1f".format(tokensPerSec)} t/s",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * Stacked Compose Canvas bar visualizing AST cyclomatic complexity distribution.
 */
@Composable
fun ComplexityDistributionBar(
    lowCount: Int,
    mediumCount: Int,
    highCount: Int,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val total = (lowCount + mediumCount + highCount).coerceAtLeast(1).toFloat()
    val lowColor = ext.success
    val medColor = ext.warning
    val highColor = ext.danger

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(6.dp))) {
            val wLow = size.width * (lowCount / total)
            val wMed = size.width * (mediumCount / total)
            val wHigh = size.width * (highCount / total)
            drawRoundRect(color = lowColor, topLeft = Offset.Zero, size = Size(wLow, size.height), cornerRadius = CornerRadius(4f, 4f))
            drawRect(color = medColor, topLeft = Offset(wLow, 0f), size = Size(wMed, size.height))
            drawRect(color = highColor, topLeft = Offset(wLow + wMed, 0f), size = Size(wHigh, size.height))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Low ($lowCount)", fontSize = 10.sp, fontFamily = JetBrainsMonoFontFamily, color = lowColor)
            Text("Med ($mediumCount)", fontSize = 10.sp, fontFamily = JetBrainsMonoFontFamily, color = medColor)
            Text("High ($highCount)", fontSize = 10.sp, fontFamily = JetBrainsMonoFontFamily, color = highColor)
        }
    }
}
