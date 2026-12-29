package com.example.ui.components

import android.content.Context
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

fun readClipboardTextCompat(
    composeClipboard: ClipboardManager,
    context: Context
): String? {
    val fromCompose = composeClipboard.getText()?.text
    if (!fromCompose.isNullOrEmpty()) return fromCompose
    return runCatching {
        val androidClipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val clip = androidClipboard?.primaryClip
        if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.coerceToText(context)?.toString()
        } else {
            null
        }
    }.getOrNull()
}

fun insertClipboardIntoField(
    current: TextFieldValue,
    pastedText: String
): TextFieldValue {
    val min = current.selection.min.coerceIn(0, current.text.length)
    val max = current.selection.max.coerceIn(0, current.text.length)
    val sanitized = pastedText.replace("\r\n", "\n").trimEnd('\n', '\r')
    val updated = current.text.substring(0, min) + sanitized + current.text.substring(max)
    val cursor = (min + sanitized.length).coerceIn(0, updated.length)
    return TextFieldValue(text = updated, selection = TextRange(cursor))
}

fun Modifier.pasteKeyHandler(
    composeClipboard: ClipboardManager,
    context: Context,
    getValue: () -> TextFieldValue,
    setValue: (TextFieldValue) -> Unit
): Modifier = this.onPreviewKeyEvent { ev ->
    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    val native = ev.nativeKeyEvent
    val isCtrlOrMeta = ev.isCtrlPressed || ev.isMetaPressed || native.isCtrlPressed || native.isMetaPressed
    val isVKey = ev.key == Key.V || native.keyCode == AndroidKeyEvent.KEYCODE_V
    val isPasteKey = ev.key == Key.Paste || native.keyCode == AndroidKeyEvent.KEYCODE_PASTE
    val isShiftInsert = (ev.isShiftPressed || native.isShiftPressed) &&
        (ev.key == Key.Insert || native.keyCode == AndroidKeyEvent.KEYCODE_INSERT)
    if ((isCtrlOrMeta && isVKey) || isPasteKey || isShiftInsert) {
        val pasted = readClipboardTextCompat(composeClipboard, context)
        if (!pasted.isNullOrEmpty()) {
            setValue(insertClipboardIntoField(getValue(), pasted))
            return@onPreviewKeyEvent true
        }
    }
    false
}
