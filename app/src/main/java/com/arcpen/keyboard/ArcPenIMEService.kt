package com.arcpen.keyboard

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo

class ArcPenIMEService : InputMethodService() {

    private var keyboardView: ArcPenView? = null
    private var lastSpaceTime = 0L
    private val DOUBLE_TAP_MS = 300L

    override fun onCreateInputView(): View {
        return ArcPenView(this).also { view ->
            keyboardView = view
            view.keyListener = object : ArcPenView.KeyListener {
                override fun onCharacter(ch: Char) {
                    currentInputConnection?.commitText(ch.toString(), 1)
                }
                override fun onBackspace() {
                    val ic = currentInputConnection ?: return
                    if (!ic.getSelectedText(0).isNullOrEmpty()) {
                        ic.commitText("", 1)
                    } else {
                        ic.deleteSurroundingText(1, 0)
                    }
                }
                override fun onSpace() {
                    val ic = currentInputConnection ?: return
                    val now = SystemClock.uptimeMillis()
                    if (now - lastSpaceTime < DOUBLE_TAP_MS &&
                        ic.getTextBeforeCursor(1, 0) == " ") {
                        // Double-tap: swap the trailing space for ". " and auto-capitalise
                        ic.deleteSurroundingText(1, 0)
                        ic.commitText(". ", 1)
                        lastSpaceTime = 0L
                        keyboardView?.shiftState = ShiftState.ONCE
                    } else {
                        ic.commitText(" ", 1)
                        lastSpaceTime = now
                    }
                }
                override fun onEnter() {
                    val ic = currentInputConnection ?: return
                    when (val behavior = EnterBehavior.forField(currentInputEditorInfo)) {
                        is EnterBehavior.PerformAction -> ic.performEditorAction(behavior.actionId)
                        EnterBehavior.PressEnterKey    -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                        EnterBehavior.InsertNewline    -> ic.commitText("\n", 1)
                    }
                }
            }
        }
    }

    // By default Android replaces the whole screen with its own text box in landscape.
    // The keyboard is short enough there to keep the app itself visible instead.
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)

        val inputType = info?.inputType ?: 0
        val inputClass = inputType and InputType.TYPE_MASK_CLASS

        // Auto-switch mode based on the field's declared input class.
        keyboardView?.mode = when (inputClass) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE -> KeyboardMode.NUMERIC
            else -> KeyboardMode.ALPHA
        }

        // Auto-capitalise at sentence start when in alpha mode.
        val autoCap = inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES != 0
        if (autoCap) keyboardView?.shiftState = ShiftState.ONCE
    }
}
