package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.ApprovalMode
import com.example.core.model.GlassThemeConfig
import com.example.core.model.ProviderPricingRate
import com.example.core.model.TaskLimits
import com.example.core.model.ThemeAccent
import com.example.core.model.ThemeMode
import com.example.core.model.UiStylePreset
import com.example.core.storage.AppPreferences
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppPreferencesBootTest {

    @Test
    fun allSettingsHydrateSynchronouslyWithoutDefaultFlashOnRestart() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val writer = AppPreferences(context)

        writer.update {
            it.copy(
                themeMode = ThemeMode.LIGHT,
                themeAccent = ThemeAccent.ROSE,
                stylePreset = UiStylePreset.EXPRESSIVE_FLUID,
                glassTheme = GlassThemeConfig(
                    blurIntensityDp = 24,
                    obsidianTintHex = "#160D21",
                    obsidianTintOpacity = 74,
                    hairlineAccentHex = "#FB7185",
                    hairlineOpacity = 85,
                    hairlineWidthDp = 1.5f,
                    ambientGlowIntensity = 82,
                    ambientGlowHex = "#8B5CF6"
                ),
                dynamicColor = true,
                highContrast = true,
                editorFontSizeSp = 17,
                editorSoftWrap = true,
                showMinimap = true,
                zenMode = true,
                ephemeralMode = true,
                fontScalePercent = 120,
                activePersonaId = "architect",
                rbacRole = "ADMIN",
                defaultApprovalMode = ApprovalMode.AUTO_APPROVE_READS,
                defaultLimits = TaskLimits(
                    maxSteps = 90,
                    maxTokens = 450_000,
                    maxWallClockMinutes = 45,
                    maxConsecutiveErrors = 8
                ),
                allowedCommands = setOf("git", "sh"),
                approvedCommandSignatures = setOf("git status"),
                webToolsEnabled = true,
                webDomainAllowlist = setOf("kotlinlang.org", "developer.android.com"),
                protectedPaths = listOf(".git/**", "secrets/*.json"),
                ignorePatterns = listOf("dist", "coverage"),
                allowCleartextLocalHosts = false,
                defaultProviderId = "prov-custom-42",
                maxExportFileBytes = 65_536,
                includeLargeFilesInExport = true,
                pricingRates = mapOf("prov-custom-42" to ProviderPricingRate(1.5, 6.0))
            )
        }

        // Simulate cold restart with a brand new AppPreferences instance reading synchronously
        val coldRestartReader = AppPreferences(context)
        val loaded = coldRestartReader.settingsState.value

        assertEquals(ThemeMode.LIGHT, loaded.themeMode)
        assertEquals(ThemeAccent.ROSE, loaded.themeAccent)
        assertEquals(UiStylePreset.EXPRESSIVE_FLUID, loaded.stylePreset)
        assertEquals(24, loaded.glassTheme.blurIntensityDp)
        assertEquals("#160D21", loaded.glassTheme.obsidianTintHex)
        assertEquals(74, loaded.glassTheme.obsidianTintOpacity)
        assertEquals("#FB7185", loaded.glassTheme.hairlineAccentHex)
        assertEquals(85, loaded.glassTheme.hairlineOpacity)
        assertEquals(1.5f, loaded.glassTheme.hairlineWidthDp, 0.001f)
        assertEquals(82, loaded.glassTheme.ambientGlowIntensity)
        assertEquals("#8B5CF6", loaded.glassTheme.ambientGlowHex)
        assertTrue(loaded.dynamicColor)
        assertTrue(loaded.highContrast)
        assertEquals(17, loaded.editorFontSizeSp)
        assertTrue(loaded.editorSoftWrap)
        assertTrue(loaded.showMinimap)
        assertTrue(loaded.zenMode)
        assertTrue(loaded.ephemeralMode)
        assertEquals(120, loaded.fontScalePercent)
        assertEquals("architect", loaded.activePersonaId)
        assertEquals("ADMIN", loaded.rbacRole)
        assertEquals(ApprovalMode.AUTO_APPROVE_READS, loaded.defaultApprovalMode)
        assertEquals(90, loaded.defaultLimits.maxSteps)
        assertEquals(450_000, loaded.defaultLimits.maxTokens)
        assertEquals(45, loaded.defaultLimits.maxWallClockMinutes)
        assertEquals(8, loaded.defaultLimits.maxConsecutiveErrors)
        assertEquals(setOf("git", "sh"), loaded.allowedCommands)
        assertEquals(setOf("git status"), loaded.approvedCommandSignatures)
        assertTrue(loaded.webToolsEnabled)
        assertEquals(setOf("kotlinlang.org", "developer.android.com"), loaded.webDomainAllowlist)
        assertEquals(listOf(".git/**", "secrets/*.json"), loaded.protectedPaths)
        assertEquals(listOf("dist", "coverage"), loaded.ignorePatterns)
        assertEquals(false, loaded.allowCleartextLocalHosts)
        assertEquals("prov-custom-42", loaded.defaultProviderId)
        assertEquals(65_536, loaded.maxExportFileBytes)
        assertTrue(loaded.includeLargeFilesInExport)
        assertEquals(1.5, loaded.pricingRates["prov-custom-42"]?.inputPerMillionUsd ?: -1.0, 0.0001)
        assertEquals(6.0, loaded.pricingRates["prov-custom-42"]?.outputPerMillionUsd ?: -1.0, 0.0001)
    }
}
