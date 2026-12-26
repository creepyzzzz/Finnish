// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0
//
// Finnish: the sound + haptic accessors MochiTheme had at mochi-compose b22d6a5 (Apache-2.0, see
// ui/feice/mochi/VENDORED.md). Mochi 0.7.1 removed them together with the haptic and sound packages; Finnish keeps
// the old system in-app, so these extensions let `MochiTheme.feedback` / `.haptic` / `.sound` keep working. The specs
// come from LocalMochiHapticSpec / LocalMochiSoundSpec, which Finnish provides at its theme roots (AppTheme for
// haptics, NeetApp / QuickAddActivity for sounds).

package ui.feice.mochi.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import ui.feice.mochi.haptic.LocalMochiHapticSpec
import ui.feice.mochi.haptic.MochiFeedback
import ui.feice.mochi.haptic.MochiHaptic
import ui.feice.mochi.haptic.MochiHapticSpec
import ui.feice.mochi.haptic.currentMochiFeedback
import ui.feice.mochi.haptic.currentMochiHaptic
import ui.feice.mochi.sound.LocalMochiSoundSpec
import ui.feice.mochi.sound.MochiSound
import ui.feice.mochi.sound.MochiSoundSpec
import ui.feice.mochi.sound.currentMochiSound

public val MochiTheme.hapticSpec: MochiHapticSpec
    @Composable @ReadOnlyComposable
    get() = LocalMochiHapticSpec.current

public val MochiTheme.soundSpec: MochiSoundSpec
    @Composable @ReadOnlyComposable
    get() = LocalMochiSoundSpec.current

public val MochiTheme.haptic: MochiHaptic
    @Composable @ReadOnlyComposable
    get() = currentMochiHaptic()

public val MochiTheme.sound: MochiSound
    @Composable @ReadOnlyComposable
    get() = currentMochiSound()

/** The single sound + haptic entry point: `MochiTheme.feedback.perform(...)`. */
public val MochiTheme.feedback: MochiFeedback
    @Composable @ReadOnlyComposable
    get() = currentMochiFeedback()
