package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAnvilColors

/**
 * Tier 8 Feature 87: High-performance Canvas code overview minimap.
 */
@Composable
fun CodeMinimap(
    content: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnvilColors.current
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val keywordColor = ext.reasoning
    val commentColor = ext.success.copy(alpha = 0.55f)
    val lines = content.lines().take(240)

    Canvas(
        modifier = modifier
            .width(56.dp)
            .fillMaxHeight()
            .background(ext.codeSurface, RoundedCornerShape(6.dp))
            .border(1.dp, ext.borderSubtle, RoundedCornerShape(6.dp))
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        if (lines.isEmpty()) return@Canvas
        val stepY = (size.height / maxOf(lines.size, 60)).coerceIn(2f, 5f)
        val lineH = (stepY * 0.65f).coerceAtLeast(1.5f)
        lines.forEachIndexed { idx, line ->
            val y = idx * stepY
            if (y > size.height) return@forEachIndexed
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEachIndexed
            val indent = (line.takeWhile { it == ' ' || it == '\t' }.length * 1.1f).coerceAtMost(size.width * 0.45f)
            val barW = ((trimmed.length / 80f) * (size.width - indent)).coerceIn(3f, size.width - indent)
            val color = when {
                trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("/*") || trimmed.startsWith("*") -> commentColor
                trimmed.startsWith("fun ") || trimmed.startsWith("class ") || trimmed.startsWith("def ") || trimmed.startsWith("object ") -> primary.copy(alpha = 0.85f)
                trimmed.startsWith("import ") || trimmed.startsWith("package ") -> keywordColor.copy(alpha = 0.6f)
                else -> muted.copy(alpha = 0.45f)
            }
            drawRect(color = color, topLeft = Offset(indent, y), size = Size(barW, lineH))
        }
    }
}
