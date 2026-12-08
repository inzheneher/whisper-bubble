package com.whisperbubble.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.delay

class DictationAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: DictationAccessibilityService? = null
            private set

        val isConnected: Boolean
            get() = instance != null

        private const val MIN_IME_HEIGHT_DP = 48
    }

    private val imeBounds = Rect()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        updateKeyboardState()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Bubble visibility follows the soft keyboard window. The window list is cheap to read
        // (no node-tree walk). Re-check shortly after each event: on some devices the IME window
        // gets its final bounds only after the show animation, without a separate event.
        if (event == null) return
        updateKeyboardState()
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, 150L)
        handler.postDelayed(recheck, 450L)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val recheck = Runnable { updateKeyboardState() }

    /** Set once an IME window has been seen; until then fall back to input focus. */
    private var imeWindowSeen = false

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(recheck)
        if (instance === this) instance = null
        BubbleStateHolder.update { it.copy(isKeyboardVisible = false) }
        super.onDestroy()
    }

    private fun updateKeyboardState() {
        val imeVisible = isImeWindowVisible()
        if (imeVisible) imeWindowSeen = true
        // Fallback for devices whose IME window is not exposed to accessibility.
        val visible = imeVisible || (!imeWindowSeen && hasInputFocus())
        if (BubbleStateHolder.state.value.isKeyboardVisible != visible) {
            BubbleStateHolder.update { it.copy(isKeyboardVisible = visible) }
        }
    }

    /** Cheap focus check: only FOCUS_INPUT lookup in the active window, no tree walk. */
    private fun hasInputFocus(): Boolean = runCatching {
        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable == true
    }.getOrDefault(false)

    /**
     * True when an input-method window with a real on-screen height is present.
     * The height check filters collapsed/minimized IME windows (e.g. a keyboard
     * reduced to a small floating handle) that some OEM keyboards keep attached.
     */
    private fun isImeWindowVisible(): Boolean {
        val minHeightPx = (MIN_IME_HEIGHT_DP * resources.displayMetrics.density).toInt()
        return runCatching {
            windows.any { window ->
                if (window.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD) return@any false
                window.getBoundsInScreen(imeBounds)
                imeBounds.height() >= minHeightPx
            }
        }.getOrDefault(false)
    }

    /**
     * Inserts [text] into the currently focused editable input field.
     * Uses ACTION_PASTE first (after a short clipboard IPC sync delay for Android 14+/One UI)
     * so custom editors like Telegram replace placeholders cleanly and insert at the cursor.
     * Falls back to ACTION_SET_TEXT if ACTION_PASTE is not supported by the target field.
     */
    suspend fun insertText(text: String): Boolean {
        if (text.isEmpty()) return false
        val focused = findFocusedEditableNode() ?: return false

        // Strategy 1: Clipboard + short IPC delay + ACTION_PASTE
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("WhisperBubble", text))
        delay(70)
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
        // 1. Direct FOCUS_INPUT on active window
        rootInActiveWindow?.let { root ->
            findEditableFromRoot(root)?.let { return it }
        }
        // 2. Scan application windows (handles Compose & overlay window focus quirks)
        for (window in windows) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = window.root ?: continue
            findEditableFromRoot(root)?.let { return it }
        }
        return null
    }

    private fun findEditableFromRoot(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { focused ->
            if (focused.isEditable) return focused
            findFirstEditableDescendant(focused)?.let { return it }
        }
        // Fallback tree walk for Jetpack Compose OutlinedTextField
        return findFocusedEditableRecursive(root, 0)
    }

    private fun findFirstEditableDescendant(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (child.isEditable) return child
            findFirstEditableDescendant(child)?.let { return it }
        }
        return null
    }

    private fun findFocusedEditableRecursive(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 20) return null
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findFocusedEditableRecursive(child, depth + 1)?.let { return it }
        }
        return null
    }
}
