@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.finnish.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.LocalTabBarLink
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarBehavior
import ui.feice.mochi.basic.MochiTabBarColors
import ui.feice.mochi.basic.MochiTabBarSearch
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.basic.TabBarLink
import ui.feice.mochi.basic.rememberMochiTabBarScrollBehavior
import ui.feice.mochi.navigation.LocalMochiBottomBarInset
import ui.feice.mochi.navigation.MochiTabPageTransition
import ui.feice.mochi.navigation.MochiTabScaffoldState
import ui.feice.mochi.navigation.mochiHideWhenCovered
import ui.feice.mochi.effect.glass.mochiBottomBackdropSource

/**
 * Where the tab bar's round + button is on screen (window px). Read by the gooey add sheet as its origin.
 * Plain field, not state: it changes only when the bar moves and nothing should recompose for it.
 */
@Stable
class AddButtonAnchor {
    var rect: Rect = Rect.Zero

    /**
     * v0.50.0 Sleeping Tickfish: the + glyph's nudge. A spring released with a velocity (damped wobble around 0);
     * read only in the glyph's graphicsLayer block, so it never recomposes anything. [dx]/[dy] = push direction, px.
     */
    val bounce = androidx.compose.animation.core.Animatable(0f)
    var dx = 0f
    var dy = 0f
}

/** v0.50.0: the + button's anchor for pages that point at it (Sleeping Tickfish). */
val LocalAddAnchor = androidx.compose.runtime.staticCompositionLocalOf<AddButtonAnchor?> { null }

/** "Tap the selected tab again" actions per tab (scroll to top). Screens register theirs with [TabReselect]. */
@Stable
class TabReselectRegistry {
    internal val actions = HashMap<Int, suspend () -> Unit>()
}

val LocalTabReselect = staticCompositionLocalOf<Pair<TabReselectRegistry, Int>?> { null }

/** Registers what a second tap on this page's tab does (usually `listState.animateScrollToItem(0)`). */
@Composable
fun TabReselect(action: suspend () -> Unit) {
    val (registry, index) = LocalTabReselect.current ?: return
    val current by rememberUpdatedState(action)
    DisposableEffect(registry, index) {
        registry.actions[index] = { current() }
        onDispose { registry.actions.remove(index) }
    }
}

/**
 * Mochi's MochiTabScaffold, rebuilt so the bar can carry a round + button on its right: MochiTabBar's own
 * trailing "search" circle (the iOS 26 separate tab-bar button) with a + glyph. It is part of Mochi's bar, so it
 * moves, deforms on press, collapses and hides with the pill exactly like Mochi's own; tapping it calls [onAdd]
 * (never enters search) and the gooey sheet grows out of it ([AddButtonAnchor]).
 *
 * Same page machinery as Mochi's scaffold: MochiTabPageTransition (depth transition, kept state per tab) and the
 * TabBarLink clock shared by pages and the pill (internal to Mochi, reached with an INVISIBLE_REFERENCE suppression;
 * re-check these three names when bumping Mochi). With Style = Liquid Glass the bar samples the pages through a bottom-strip backdrop (v0.6.0).
 */
@Composable
fun NeetTabScaffold(
    items: ImmutableList<MochiTabItem>,
    state: MochiTabScaffoldState,
    colors: MochiTabBarColors,
    behavior: MochiTabBarBehavior,
    background: Color,
    collapseOnScroll: Boolean,
    anchor: AddButtonAnchor,
    addLabel: String,
    addIcon: @Composable (tint: Color) -> Unit,
    onAdd: () -> Unit,
    content: @Composable (index: Int) -> Unit,
) {
    val scrollBehavior = rememberMochiTabBarScrollBehavior()
    // Style = Liquid Glass: the pill and its + are Mochi glass sampling the page under them (same wiring as
    // MochiTabScaffold: a bottom-strip backdrop recorded from the pages). Solid: no backdrop, Mochi's solid pill.
    val barGlass = ui.feice.mochi.theme.LocalMochiMaterials.current.bar
    val backdrop = if (barGlass != null) ui.feice.mochi.effect.glass.rememberMochiBackdrop(background) else null
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    val estimatedBarPx = navBottomPx + with(density) { (behavior.height + BarVerticalPadding * 2).roundToPx() }
    var barPx by remember { mutableIntStateOf(estimatedBarPx) }
    val captureMinPx = with(density) { 136.dp.roundToPx() }
    val capturePadPx = with(density) { 48.dp.roundToPx() }
    val captureHeight: () -> Int = remember(navBottomPx, captureMinPx, capturePadPx) {
        { maxOf(barPx, captureMinPx + navBottomPx) + capturePadPx }
    }
    val registry = remember { TabReselectRegistry() }
    val select: (Int) -> Unit = remember(state, scrollBehavior) {
        { index ->
            state.select(index)
            scrollBehavior.expand()
        }
    }
    // Turning the setting off while shrunk: open the bar again.
    androidx.compose.runtime.LaunchedEffect(collapseOnScroll) { if (!collapseOnScroll) scrollBehavior.expand() }
    val pages = remember(items.size) { List(items.size) { it } }
    val link = remember(state) { TabBarLink(state.selectedIndex) }
    val currentOnAdd by rememberUpdatedState(onAdd)
    val search = remember(addLabel, addIcon, anchor) {
        MochiTabBarSearch(
            active = false,
            onActiveChange = { if (it) currentOnAdd() },
            query = "",
            onQueryChange = {},
            placeholder = addLabel,
            icon = { tint ->
                // The icon's parent is the whole round button: remember where it is for the gooey sheet.
                Box(Modifier.onGloballyPositioned { c -> c.parentLayoutCoordinates?.let { anchor.rect = it.boundsInWindow() } }) {
                    Box(
                        Modifier.graphicsLayer {
                            val b = anchor.bounce.value
                            if (b != 0f) {
                                scaleX = 1f + 0.5f * b
                                scaleY = 1f + 0.5f * b
                                translationX = b * anchor.dx
                                translationY = b * anchor.dy
                            }
                        },
                    ) { addIcon(tint) }
                }
            },
        )
    }
    Box(Modifier.fillMaxSize().background(background)) {
        CompositionLocalProvider(LocalMochiBottomBarInset provides with(density) { barPx.toDp() }) {
            MochiTabPageTransition(
                targetState = state.selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (backdrop != null) Modifier.mochiBottomBackdropSource(backdrop, captureHeight) else Modifier)
                    .then(if (collapseOnScroll) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else Modifier),
                pages = null, // swipe rows and the grid own horizontal drags
                onPageChange = select,
                background = background,
                link = link,
                linkIndex = { it },
            ) { page ->
                CompositionLocalProvider(LocalTabReselect provides (registry to page)) { content(page) }
            }
        }
        // v0.41.0: Mochi's old tab bar feedback (MochiOldFeedback.kt): Selection on a tap that changes the tab,
        // tick() each time the held pill passes a tab (0.7.1 ticks at both moments; a tick followed at once by
        // onSelect is the tap), Light on a tap of the collapsed bar.
        val tabFeedback = ui.feice.mochi.haptic.rememberMochiFeedback()
        val tabClaim = remember { com.finnish.app.ui.components.HapticClaim() }
        CompositionLocalProvider(LocalTabBarLink provides link) { com.finnish.app.ui.components.MochiHapticTap(onHaptic = { c ->
            if (com.finnish.app.ui.components.isTick(c)) tabClaim.arm { tabFeedback.tick() }
        }) {
            MochiTabBar(
                selectedIndex = state.selectedIndex,
                onSelect = { index ->
                    if (tabClaim.claim()) tabFeedback.perform(ui.feice.mochi.sound.MochiSoundCue.Selection)
                    select(index)
                },
                items = items,
                colors = colors,
                behavior = behavior,
                material = barGlass,
                backdrop = backdrop,
                search = search,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { barPx = it.height }
                    .then(tabTargets(anchor, items.size))
                    .then(collapsedTapFeedback(scrollBehavior, tabFeedback))
                    .mochiHideWhenCovered()
                    .padding(horizontal = 20.dp, vertical = BarVerticalPadding),
                // Always the same instance, even with the setting off: MochiTabBar captures it once in a
                // remember { derivedStateOf } (showCollapsed). Passing null first and the behaviour later left that
                // check stuck at "expanded", so the pill shrank while its tab labels stayed drawn at full width and the
                // + slid over them (v0.4.0 bug). With the setting off the list simply never feeds it scroll.
                scrollBehavior = scrollBehavior,
                onReselect = { index ->
                    scrollBehavior.expand()
                    scope.launch { registry.actions[index]?.invoke() }
                },
            )
        } }
    }
}

private val BarVerticalPadding = 10.dp

/**
 * v0.41.0: b22d6a5's MochiTabBar played Light when the collapsed (shrunk) bar was tapped to open it again. Mochi 0.7.1
 * plays nothing there; this watches the bar's touches (never consumes) and plays it when a tap starts on the bar while
 * it is more than half collapsed (MochiTabBarScrollBehavior.fraction, a Mochi internal like the ones above).
 */
private fun collapsedTapFeedback(
    behavior: ui.feice.mochi.basic.MochiTabBarScrollBehavior,
    feedback: ui.feice.mochi.haptic.MochiFeedback,
): Modifier = Modifier.pointerInput(behavior, feedback) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
        if (behavior.fraction.value <= 0.5f) return@awaitEachGesture
        while (true) {
            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (!ch.pressed) {
                feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Light)
                break
            }
        }
    }
}

/**
 * Guide targets for the tab bar (v0.9.0): "tab0".."tabN" = an equal share of the pill (the bar minus the round +),
 * and "add" = the + itself. Coordinates are read only while the guide or a tip is showing.
 */
@Composable
private fun tabTargets(anchor: AddButtonAnchor, count: Int): Modifier {
    val guide = com.finnish.app.ui.guide.LocalGuide.current ?: return Modifier
    val density = LocalDensity.current
    val holder = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    androidx.compose.runtime.DisposableEffect(guide, count) {
        val gapPx = with(density) { 10.dp.toPx() }
        val padPx = with(density) { 20.dp.toPx() } to with(density) { BarVerticalPadding.toPx() }
        fun bar(): androidx.compose.ui.geometry.Rect? {
            val c = holder[0]?.takeIf { it.isAttached } ?: return null
            val b = c.boundsInRoot()
            // The modifier sits before the bar's padding: take the padding back off.
            return androidx.compose.ui.geometry.Rect(b.left + padPx.first, b.top + padPx.second, b.right - padPx.first, b.bottom - padPx.second)
        }
        for (i in 0 until count) {
            guide.register("tab$i") {
                val b = bar() ?: return@register null
                val plus = anchor.rect
                val right = if (plus.width > 0f && plus.left > b.left) plus.left - gapPx else b.right
                val seg = (right - b.left) / count
                // Height from the round + (the pill's own bounds include extra padding): same height, same centre.
                val top = if (plus.height > 0f) plus.top else b.top
                val bottom = if (plus.height > 0f) plus.bottom else b.bottom
                androidx.compose.ui.geometry.Rect(b.left + seg * i, top, b.left + seg * (i + 1), bottom)
            }
        }
        guide.register(com.finnish.app.ui.guide.Targets.Add) { anchor.rect.takeIf { it.width > 0f && bar() != null } }
        onDispose { }
    }
    return Modifier.onPlaced { holder[0] = it }
}
