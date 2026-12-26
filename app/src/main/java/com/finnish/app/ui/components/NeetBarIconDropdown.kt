@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

// Copyright 2026, mochi-compose contributors (MochiBarIconDropdown in MochiBarButtons.kt), modified for NEET Tracker.
// SPDX-License-Identifier: Apache-2.0

package com.finnish.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    // v0.41.0: Mochi's old menu sounds + haptics (MochiOldFeedback.kt).
    CompositionLocalProvider(LocalBarControlGlass provides glass, LocalBarFlex provides flex) { MenuFeedbackScope { menu ->
        MochiIconDropdown(
            expanded = expanded,
            onExpandedChange = onExpandedChange,
            items = items,
            onItemClick = { i ->
                menu.chosen(items.getOrNull(i))
                onItemClick(i)
            },
            modifier = modifier.barShape(null, colors, glass),
            enabled = enabled,
            colors = MochiDropdownDefaults.iconDropdownColors(buttonColor = colors.container, buttonContentColor = colors.content),
            behavior = behavior,
            size = MochiButtonDefaults.BarItemSize,
        ) {
            Box(contentAlignment = Alignment.Center) { icon() }
        }
    } }
}

/**
 * v0.21.0: the app's ··· bar menu (the Syllabus menu's behaviour: Settings > Menus open / Open with, iOS item layout,
 * aligned to the end), shared by Today and the chapter page.
 */
@Composable
fun NeetBarMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: ImmutableList<MochiItem>,
    description: String,
    modifier: Modifier = Modifier,
) {
    val settings = com.finnish.app.ui.theme.LocalSettings.current
    NeetBarIconDropdown(
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        items = items,
        onItemClick = {},
        modifier = modifier.semantics { contentDescription = description },
        behavior = ui.feice.mochi.basic.MochiDropdownDefaults.behavior(
            openMode = if (settings.menuStyle == com.finnish.app.data.settings.MenuStyle.Wrap) ui.feice.mochi.basic.MochiOpenMode.Cover else ui.feice.mochi.basic.MochiOpenMode.Detach,
            trigger = if (settings.menuTrigger == com.finnish.app.data.settings.MenuTrigger.Press) ui.feice.mochi.basic.MochiTrigger.Press else ui.feice.mochi.basic.MochiTrigger.LongPress,
            pressStyle = ui.feice.mochi.basic.MochiPressStyle.Grow,
            itemLayout = ui.feice.mochi.basic.MochiItemLayout.Ios,
            align = ui.feice.mochi.basic.MochiAlign.End,
        ),
    ) { com.finnish.app.ui.icons.SFIcon(com.finnish.app.ui.icons.SFIcons.Ellipsis) }
}
