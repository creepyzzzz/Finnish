@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.finnish.app.ui.components

import ui.feice.mochi.basic.MochiSheetState

/**
 * v0.44.4: true from show() until the sheet's close animation has finished (Mochi's internal `composed`), unlike
 * `isVisible`, which turns false the moment hide() is called. Re-check `requested` / `composed` when bumping Mochi.
 */
fun MochiSheetState.onScreen(): Boolean = requested || composed
