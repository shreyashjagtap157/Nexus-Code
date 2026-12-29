package com.example

import com.example.core.model.GlassThemeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlassThemeConfigTest {

    @Test
    fun normalizeHexColor_handlesShortLongAndAlphaForms() {
        assertEquals("#AABBCC", GlassThemeConfig.normalizeHexColor("#abc"))
        assertEquals("#00FF88", GlassThemeConfig.normalizeHexColor("0f8"))
        assertEquals("#38BDF8", GlassThemeConfig.normalizeHexColor("#38bdf8"))
        assertEquals("#38BDF8", GlassThemeConfig.normalizeHexColor("38bdf8"))
        assertEquals("#112233", GlassThemeConfig.normalizeHexColor("#80112233"))
        assertEquals("#0B1224", GlassThemeConfig.normalizeHexColor("  #0b1224  "))
    }

    @Test
    fun normalizeHexColor_rejectsInvalidInputs() {
        assertNull(GlassThemeConfig.normalizeHexColor(null))
        assertNull(GlassThemeConfig.normalizeHexColor(""))
        assertNull(GlassThemeConfig.normalizeHexColor("#12"))
        assertNull(GlassThemeConfig.normalizeHexColor("#12345"))
        assertNull(GlassThemeConfig.normalizeHexColor("#ZZZZZZ"))
        assertNull(GlassThemeConfig.normalizeHexColor("not-a-color"))
    }

    @Test
    fun parseArgbLong_returnsOpaqueArgbValue() {
        assertEquals(0xFF0B1224L, GlassThemeConfig.parseArgbLong("#0B1224"))
        assertEquals(0xFF38BDF8L, GlassThemeConfig.parseArgbLong("38bdf8"))
        assertEquals(0xFFFF00AAL, GlassThemeConfig.parseArgbLong("#f0a"))
        assertNull(GlassThemeConfig.parseArgbLong("invalid"))
    }

    @Test
    fun normalized_clampsOutOfRangeValuesAndFallsBackOnBadHex() {
        val raw = GlassThemeConfig(
            blurIntensityDp = 99,
            obsidianTintHex = "bad-hex",
            obsidianTintOpacity = 5,
            hairlineAccentHex = "xyz",
            hairlineOpacity = 150,
            hairlineWidthDp = 9.0f,
            ambientGlowIntensity = 180,
            ambientGlowHex = "not-hex"
        )
        val norm = raw.normalized()
        assertEquals(32, norm.blurIntensityDp)
        assertEquals(GlassThemeConfig.DEFAULT_OBSIDIAN_TINT_HEX, norm.obsidianTintHex)
        assertEquals(35, norm.obsidianTintOpacity)
        assertNull(norm.hairlineAccentHex)
        assertEquals(100, norm.hairlineOpacity)
        assertEquals(2.5f, norm.hairlineWidthDp, 0.001f)
        assertEquals(100, norm.ambientGlowIntensity)
        assertNull(norm.ambientGlowHex)
    }

    @Test
    fun normalized_clampsLowBoundsAndPreservesValidHairlineHex() {
        val raw = GlassThemeConfig(
            blurIntensityDp = -10,
            obsidianTintHex = "#0f172a",
            obsidianTintOpacity = 120,
            hairlineAccentHex = "a78bfa",
            hairlineOpacity = -5,
            hairlineWidthDp = 0.0f,
            ambientGlowIntensity = -25,
            ambientGlowHex = "#8b5cf6"
        )
        val norm = raw.normalized()
        assertEquals(0, norm.blurIntensityDp)
        assertEquals("#0F172A", norm.obsidianTintHex)
        assertEquals(98, norm.obsidianTintOpacity)
        assertEquals("#A78BFA", norm.hairlineAccentHex)
        assertEquals(10, norm.hairlineOpacity)
        assertEquals(0.5f, norm.hairlineWidthDp, 0.001f)
        assertEquals(0, norm.ambientGlowIntensity)
        assertEquals("#8B5CF6", norm.ambientGlowHex)
    }
}
