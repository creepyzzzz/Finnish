package com.finnish.app.ui.components

import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/*
 * v0.41.0 (Mochi 0.7.1): Mochi's components now fire plain system haptics themselves (`MochiHaptics`:
 * view.performHapticFeedback(CLOCK_TICK / CONFIRM / ...) on the Compose view, no strength, no Vibration switch).
 * Finnish keeps Mochi's OLD sound + haptic system (vendored ui.feice.mochi.haptic / .sound) and plays the old cue at
 * each control's old moment itself, so the new built-in haptics would double every vibration and ignore Settings.
 *
 * [install] turns the per-view haptic flag off on every view of the window (the activity's Compose view and the
 * overlay hosts Mochi adds to the decor view for menus, sheets and dialogs), re-applied after each layout pass so
 * late overlays are covered too. A plain performHapticFeedback(constant) then does nothing. The vendored old system
 * is unaffected: it uses the Vibrator or performHapticFeedback(..., FLAG_IGNORE_VIEW_SETTING).
 *
 * Compose's own haptics (text selection handles, long press) go through [UnmutedHapticFeedback], which lifts the
 * flag for the duration of the call, so they behave as before.
 */
object SystemHapticMute {
    fun install(window: Window) {
        val decor = window.decorView
        mute(decor)
        decor.viewTreeObserver.addOnGlobalLayoutListener { mute(decor) }
    }

    private fun mute(v: View) {
        if (v.isHapticFeedbackEnabled) v.isHapticFeedbackEnabled = false
        if (v is ViewGroup) for (i in 0 until v.childCount) mute(v.getChildAt(i))
    }
}

/** Compose's host haptic feedback with the view's haptic flag lifted for the call (see [SystemHapticMute]). */
class UnmutedHapticFeedback(private val view: View, private val host: HapticFeedback) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        val was = view.isHapticFeedbackEnabled
        view.isHapticFeedbackEnabled = true
        try {
            host.performHapticFeedback(hapticFeedbackType)
        } finally {
            view.isHapticFeedbackEnabled = was
        }
    }
}
