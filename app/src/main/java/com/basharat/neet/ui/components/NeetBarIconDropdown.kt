@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

// Copyright 2026, mochi-compose contributors (MochiBarIconDropdown in MochiBarButtons.kt), modified for NEET Tracker.
// SPDX-License-Identifier: Apache-2.0

package com.basharat.neet.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.collections.immutable.ImmutableList
import ui.feice.mochi.basic.BarFlex
import ui.feice.mochi.basic.LocalBarControlGlass
import ui.feice.mochi.basic.LocalBarFlex
import ui.feice.mochi.basic.MochiButtonColors
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiDropdownBehavior
import ui.feice.mochi.basic.MochiDropdownDefaults
import ui.feice.mochi.basic.MochiIconDropdown
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.barGlass
import ui.feice.mochi.basic.barShape

/**
 * Mochi's [ui.feice.mochi.basic.MochiBarIconDropdown] (the top-bar ··· with the same glass or solid material as
 * MochiBarIconButton and MochiBackButton) plus a [behavior] parameter, which Mochi's version does not take and the
 * Syllabus ··· needs for the "Menus open / Open with" settings. v0.6.0 used a plain MochiIconDropdown there, which is
 * never glass (it only reads the bar's glass when a bar button provides it), so the ··· stayed solid under Liquid Glass.
 * Re-check against MochiBarIconDropdown when bumping Mochi.
 */
@Composable
fun NeetBarIconDropdown(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: ImmutableList<MochiItem>,
    onItemClick: (Int) -> Unit,
    behavior: MochiDropdownBehavior,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: MochiButtonColors = MochiButtonDefaults.barColors(),
    icon: @Composable () -> Unit,
) {
    val glass = barGlass(colors)
    val flex = remember { BarFlex() }
    CompositionLocalProvider(LocalBarControlGlass provides glass, LocalBarFlex provides flex) {
        MochiIconDropdown(
            expanded = expanded,
            onExpandedChange = onExpandedChange,
            items = items,
            onItemClick = onItemClick,
            modifier = modifier.barShape(null, colors, glass),
            enabled = enabled,
            colors = MochiDropdownDefaults.iconDropdownColors(buttonColor = colors.container, buttonContentColor = colors.content),
            behavior = behavior,
            size = MochiButtonDefaults.BarItemSize,
        ) {
            Box(contentAlignment = Alignment.Center) { icon() }
        }
    }
}
