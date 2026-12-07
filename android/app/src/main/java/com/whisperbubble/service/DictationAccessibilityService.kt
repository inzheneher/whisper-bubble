package com.whisperbubble.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

class DictationAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: DictationAccessibilityService? = null
            private set

        val isConnected: Boolean
            get() = instance != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        updateTextFocusState()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        updateTextFocusState()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        BubbleStateHolder.update { it.copy(isTextFieldFocused = false) }
        super.onDestroy()
    }

    private fun updateTextFocusState() {
        val focused = findFocusedEditableNode() != null || isImeWindowVisible()
        if (BubbleStateHolder.state.value.isTextFieldFocused != focused) {
            BubbleStateHolder.update { it.copy(isTextFieldFocused = focused) }
        }
    }

    private fun isImeWindowVisible(): Boolean {
        return runCatching {
            windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        }.getOrDefault(false)
    }

    /**
     * Inserts [text] into the currently focused editable input field.
     * Uses ACTION_PASTE first so custom editors (like Telegram's EditTextCaption with "Message"
     * placeholder) cleanly replace placeholders and insert at the exact cursor position.
     * Falls back to ACTION_SET_TEXT if ACTION_PASTE is not supported by the target field.
     */
    fun insertText(text: String): Boolean {
        if (text.isEmpty()) return false
        val focused = findFocusedEditableNode() ?: return false

        // Strategy 1: Clipboard + ACTION_PASTE (cleanest across Telegram, WhatsApp, browsers)
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("WhisperBubble", text))
        if (focused.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
            return true
        }

        // Strategy 2: Direct ACTION_SET_TEXT fallback
        val existing = focused.text?.toString()
        val hintText = focused.hintText?.toString()
        val isPlaceholder = focused.isShowingHintText ||
            existing.isNullOrEmpty() ||
            (!hintText.isNullOrEmpty() && existing == hintText)
        val currentText = if (isPlaceholder) "" else existing.orEmpty()

        val selStart = focused.textSelectionStart.takeIf { it >= 0 } ?: currentText.length
        val selEnd = focused.textSelectionEnd.takeIf { it >= 0 } ?: currentText.length
        val safeStart = minOf(selStart, selEnd).coerceIn(0, currentText.length)
        val safeEnd = maxOf(selStart, selEnd).coerceIn(0, currentText.length)

        val prefix = currentText.substring(0, safeStart)
        val suffix = currentText.substring(safeEnd)
        val needsSpace = prefix.isNotEmpty() && !prefix.last().isWhitespace() && !text.first().isWhitespace()
        val insertChunk = if (needsSpace) " $text" else text
        val merged = prefix + insertChunk + suffix

        val setArgs = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, merged)
        }
        val setOk = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)
        if (setOk) {
            val newCursor = (prefix.length + insertChunk.length).coerceIn(0, merged.length)
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newCursor)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newCursor)
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            return true
        }

        return false
    }

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        // First check active window
        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { node ->
            if (node.isEditable) return node
        }
        // Fallback: scan interactive windows
        for (window in windows) {
            val root = window.root ?: continue
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isEditable) {
                return focused
            }
        }
        return null
    }
}
