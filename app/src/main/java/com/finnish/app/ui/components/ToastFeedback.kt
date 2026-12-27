@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.finnish.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import java.util.WeakHashMap
import ui.feice.mochi.basic.MochiToastData
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.haptic.rememberMochiFeedback

/*
 * v0.41.0 (Mochi 0.7.1): MochiToastHost no longer plays the old arrival feedback and `show()` lost its `feedback`
 * parameter. This restores both exactly as at Mochi b22d6a5: `show(..., feedback = kind)` records the kind for that
 * toast (default Subtle, as before) and [ToastArrivalFeedback], placed beside each MochiToastHost, plays
 * `feedback.arrival(kind, isBanner = false)` when a toast appears (the host's old LaunchedEffect moment).
 * Reads MochiToastState.current, a Mochi internal (INVISIBLE_REFERENCE): re-check it when bumping Mochi.
 * The old host also called `feedback.tap()` on a toast tap; that is a no-op on Finnish's IosLike/Off profiles.
 */
private val toastKinds = WeakHashMap<MochiToastData, MochiFeedbackKind>()

/** Mochi's [MochiToastState.show] plus the old `feedback` kind played when it appears. */
fun MochiToastState.show(
    title: String,
    subtitle: String? = null,
    icon: (@Composable (tint: Color) -> Unit)? = null,
    durationMillis: Long = 2200,
    onClick: (() -> Unit)? = null,
    feedback: MochiFeedbackKind,
) {
    show(title = title, subtitle = subtitle, icon = icon, durationMillis = durationMillis, onClick = onClick)
    current?.let { synchronized(toastKinds) { toastKinds[it] = feedback } }
}

/**
 * v0.43.0: Mochi 0.7.1's undo toast (countdown ring, action label; tap = [onUndo]) plus the old `feedback` kind played
 * when it appears. Returns the toast's data (its identity tells when it is gone or replaced), or null.
 */
fun MochiToastState.showUndo(title: String, actionLabel: String, feedback: MochiFeedbackKind, durationMillis: Long = 5000L, onUndo: () -> Unit): MochiToastData? {
    // v0.44.1: Mochi's default is 5000 ms; Paper Plane slow motion passes a longer countdown.
    showUndo(title, actionLabel, durationMillis, onUndo)
    return current?.also { synchronized(toastKinds) { toastKinds[it] = feedback } }
}

/** Plays the old toast arrival feedback for [state]; put it next to the MochiToastHost of the same state. */
@Composable
fun ToastArrivalFeedback(state: MochiToastState) {
    val feedback = rememberMochiFeedback()
    val t = state.current
    LaunchedEffect(t) {
        if (t != null) {
            val kind = synchronized(toastKinds) { toastKinds[t] } ?: MochiFeedbackKind.Subtle
            feedback.arrival(kind = kind, isBanner = false)
        }
    }
}
