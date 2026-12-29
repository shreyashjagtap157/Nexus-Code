package com.example.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

enum class AppHapticTrigger {
    CODE_COMPLETION,
    GIT_COMMIT_SUCCESS,
    TERMINAL_COMMAND
}

/**
 * Triggers subtle hardware-calibrated haptic pulses using Android's zero-permission
 * View.performHapticFeedback constants (with Compose HapticFeedback fallback).
 */
fun performAppHaptic(
    view: View,
    composeHaptic: HapticFeedback,
    trigger: AppHapticTrigger,
    enabled: Boolean = true
) {
    if (!enabled) return
    val dispatched = runCatching {
        val constant = when (trigger) {
            AppHapticTrigger.CODE_COMPLETION -> HapticFeedbackConstants.CLOCK_TICK
            AppHapticTrigger.GIT_COMMIT_SUCCESS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.CONFIRM
                } else {
                    HapticFeedbackConstants.KEYBOARD_TAP
                }
            }
            AppHapticTrigger.TERMINAL_COMMAND -> HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(constant)
    }.getOrDefault(false)

    if (!dispatched) {
        val fallback = when (trigger) {
            AppHapticTrigger.CODE_COMPLETION -> HapticFeedbackType.TextHandleMove
            AppHapticTrigger.GIT_COMMIT_SUCCESS -> HapticFeedbackType.LongPress
            AppHapticTrigger.TERMINAL_COMMAND -> HapticFeedbackType.TextHandleMove
        }
        runCatching { composeHaptic.performHapticFeedback(fallback) }
    }
}

@Composable
fun rememberAppHapticPerformer(enabled: Boolean): (AppHapticTrigger) -> Unit {
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    return remember(view, haptic, enabled) {
        { trigger -> performAppHaptic(view, haptic, trigger, enabled) }
    }
}
