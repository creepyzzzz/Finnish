package com.finnish.app.ui.settings

import ui.feice.mochi.theme.feedback
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.finnish.app.data.AppIcon
import com.finnish.app.data.AppIconSwitcher
import com.finnish.app.data.AppIcons
import com.finnish.app.data.IconGroup
import com.finnish.app.ui.components.ProvideBarBlur
import com.finnish.app.ui.components.RoundCheck
import com.finnish.app.ui.components.barBlur
import com.finnish.app.ui.components.cardShape
import com.finnish.app.ui.components.neetListSection
import com.finnish.app.ui.theme.LocalPageVeil
import com.finnish.app.ui.theme.LocalSettings
import com.finnish.app.ui.theme.NeetPage
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme

/*
 * Settings > App Icon (v0.8.0): the chosen icon large at the top (name + one-line description), then the 16
 * Tickfish icons grouped Theme / Pose / Style / Season / Mode as squircle tiles. Tap = switch the launcher alias at
 * once (AppIconSwitcher, DONT_KILL_APP), Mochi press deform + bounce, the tick draws in, haptic toggle-on.
 */
@Composable
fun AppIconPage() {
    val c = LocalSettingsController.current ?: return
    val s = LocalSettings.current
    val context = LocalContext.current.applicationContext
    val activity = LocalContext.current.findActivity()
    val feedback = MochiTheme.feedback
    val selected = AppIcons.byKey(s.appIcon)
    val pick: (AppIcon) -> Unit = { icon ->
        if (icon != selected) {
            feedback.perform(MochiSoundCue.ToggleOn)
            c.set { it.copy(appIcon = icon.key) }
            c.saveNow()
            AppIconSwitcher.request(context, icon)
            activity?.let { AppIconSwitcher.applyTaskDescription(it, icon) }
        } else {
            feedback.perform(MochiSoundCue.Selection, scale = 0.6f)
        }
    }
    NeetPage {
        ProvideBarBlur {
            MochiLazyCompactTitleScaffold(
                title = SettingsPage.AppIcon.title,
                navigationIcon = { MochiBackButton() },
                background = LocalPageVeil.current,
            ) {
                item(key = "hero", contentType = "hero") { IconHero(selected, Modifier.barBlur()) }
                val groups = IconGroup.entries
                groups.forEachIndexed { gi, group ->
                    val icons = AppIcons.all.filter { it.group == group }
                    neetListSection(
                        "g-${group.name}",
                        header = group.name,
                        footer = if (gi == groups.lastIndex) "Your home screen icon may take a moment to update." else null,
                    ) {
                        row(key = "tiles") { IconTiles(icons, selected, pick) }
                    }
                }
            }
        }
    }
}

/** The adaptive icon drawn like a launcher does: background + foreground layers (108 dp) cropped to the squircle. */
@Composable
fun AppIconImage(icon: AppIcon, size: Dp, modifier: Modifier = Modifier) {
    val shape = MochiRoundedRectangle(size * 0.225f)
    val hairline = MochiTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    Box(
        modifier.size(size).clip(shape).border(0.5.dp, hairline, shape),
        contentAlignment = Alignment.Center,
    ) {
        // The visible part of an adaptive layer is its middle 72 of 108 dp, so draw each layer 1.5x and let the clip crop it.
        Image(painterResource(icon.bg), null, Modifier.requiredSize(size * 1.5f), contentScale = ContentScale.FillBounds)
        Image(painterResource(icon.fg), null, Modifier.requiredSize(size * 1.5f), contentScale = ContentScale.FillBounds)
    }
}

@Composable
private fun IconHero(icon: AppIcon, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    val reduce = mochiReduceMotion()
    Column(
        modifier
            .fillMaxWidth()
            .background(MochiListDefaults.colors().container, cardShape())
            .padding(vertical = 18.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                if (reduce) fadeIn(snap()) togetherWith fadeOut(snap())
                else (fadeIn(tween(180)) + scaleIn(spring(0.62f, 380f), initialScale = 0.82f)) togetherWith fadeOut(tween(120))
            },
            label = "heroIcon",
        ) { shown ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AppIconImage(shown, 84.dp)
                Spacer(Modifier.height(12.dp))
                Text(shown.name, style = MochiTheme.textStyles.navTitle, color = cs.onSurface, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(
                    shown.description,
                    style = MochiTheme.textStyles.footnote.copy(textAlign = TextAlign.Center),
                    color = cs.onSurfaceVariant,
                    maxLines = 3,
                )
            }
        }
    }
}

/** One group's tiles: as many columns as fit (3 to 5, ~80 dp each); short rows stay left-aligned. */
@Composable
private fun IconTiles(icons: List<AppIcon>, selected: AppIcon, onPick: (AppIcon) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().barBlur().padding(horizontal = 10.dp, vertical = 12.dp)) {
        val columns = (maxWidth / 80.dp).toInt().coerceIn(3, 5)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            icons.chunked(columns).forEach { line ->
                Row(Modifier.fillMaxWidth()) {
                    line.forEach { icon ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                            IconTile(icon, icon == selected) { onPick(icon) }
                        }
                    }
                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun IconTile(icon: AppIcon, isSelected: Boolean, onClick: () -> Unit) {
    val cs = MochiTheme.colorScheme
    val reduce = mochiReduceMotion()
    val accent = cs.primary
    val ring by animateDpAsState(if (isSelected) 2.5.dp else 0.dp, if (reduce) snap() else spring(0.6f, 600f), label = "iconRing")
    val badge by animateFloatAsState(if (isSelected) 1f else 0f, if (reduce) snap() else spring(0.55f, 520f), label = "iconBadge")
    Column(
        Modifier
            .width(76.dp)
            .semantics {
                contentDescription = "${icon.name} icon"
                selected = isSelected
                role = Role.RadioButton
            }
            .mochiPressDeform(scale = 0.9f)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            val iconSize = 60.dp
            val gap = 3.dp
            // Selected ring: accent outline 3 dp outside the icon, same continuous corner.
            Box(
                Modifier
                    .size(iconSize + gap * 2 + 5.dp)
                    .border(ring, if (ring > 0.dp) accent else accent.copy(alpha = 0f), MochiRoundedRectangle((iconSize + gap * 2 + 5.dp) * 0.235f)),
            )
            AppIconImage(icon, iconSize, Modifier.mochiBounce(if (isSelected) icon.key else null, depth = 0.12f))
            // Tick badge: pops in on a spring and draws its tick (RoundCheck) when selected.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .graphicsLayer {
                        alpha = badge.coerceIn(0f, 1f)
                        scaleX = 0.5f + 0.5f * badge
                        scaleY = 0.5f + 0.5f * badge
                    }
                    .size(24.dp)
                    .background(MochiListDefaults.colors().container, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                RoundCheck(checked = isSelected, size = 20.dp, badge = false)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            icon.name,
            style = if (isSelected) {
                MochiTheme.textStyles.footnote.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, textAlign = TextAlign.Center)
            } else {
                MochiTheme.textStyles.footnote.copy(textAlign = TextAlign.Center)
            },
            color = if (isSelected) accent else cs.onSurface,
            maxLines = 2,
        )
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
