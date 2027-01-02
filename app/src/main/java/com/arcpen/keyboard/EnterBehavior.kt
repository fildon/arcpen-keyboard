package com.arcpen.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo

/** What the ENT button should do in a given field. */
sealed class EnterBehavior {
    /** Trigger the field's own action (search, send, go, …). */
    data class PerformAction(val actionId: Int) : EnterBehavior()

    /** Press a real Enter key and let the app decide what it means. */
    object PressEnterKey : EnterBehavior()

    /** Insert a line break. */
    object InsertNewline : EnterBehavior()

    companion object {
        /**
         * The app's declared action wins, even in multi-line fields: an app that wants
         * Enter to mean newline there says so with IME_FLAG_NO_ENTER_ACTION (the framework
         * sets it automatically for multi-line TextViews).
         *
         * With no usable action, multi-line fields get a newline. Single-line fields get an
         * Enter key press, because newline text is never useful there but many apps listen
         * for the key.
         */
        fun forField(info: EditorInfo?): EnterBehavior {
            val options = info?.imeOptions ?: 0
            val inputType = info?.inputType ?: 0

            if (info != null && options and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0) {
                // A custom label ("Post", "Join", …) comes with its own action id.
                if (info.actionLabel != null) return PerformAction(info.actionId)

                val action = options and EditorInfo.IME_MASK_ACTION
                if (action != EditorInfo.IME_ACTION_NONE &&
                    action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                    return PerformAction(action)
                }
            }

            val isMultiLine =
                inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
                inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
            return if (isMultiLine) InsertNewline else PressEnterKey
        }
    }
}
