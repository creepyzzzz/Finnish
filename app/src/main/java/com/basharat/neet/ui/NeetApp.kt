package com.basharat.neet.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.basharat.neet.data.Subject
import com.basharat.neet.ui.common.Routes
import com.basharat.neet.ui.syllabus.ChapterScreen
import com.basharat.neet.ui.syllabus.EditOrderScreen
import com.basharat.neet.ui.syllabus.SyllabusScreen
import com.basharat.neet.ui.components.ConfettiOverlay
import com.basharat.neet.ui.components.ConfettiState
import com.basharat.neet.ui.components.LocalConfetti
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.icons.SFIconProvider
import com.basharat.neet.ui.icons.SFIcons
import com.basharat.neet.ui.theme.AppTheme
import com.basharat.neet.ui.theme.LocalAppColors
import com.basharat.neet.ui.theme.LocalPageVeil
import com.basharat.neet.ui.theme.NeetPage
import com.basharat.neet.ui.theme.ProvideBackdrop
import com.basharat.neet.ui.today.TodayScreen
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.MochiTabScaffold
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState
import ui.feice.mochi.sound.LocalMochiSoundSpec
import ui.feice.mochi.sound.MochiSoundSpec
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.theme.ProvideMochiIcons
import androidx.compose.runtime.remember

/** Selected tab shows the filled symbol, like iOS. */
private val AppTabs = persistentListOf(
    MochiTabItem(
        label = "Today",
        selectedIcon = { tint -> SFIcon(SFIcons.ChecklistFill, tint = tint, size = 24.dp) },
    ) { tint -> SFIcon(SFIcons.Checklist, tint = tint, size = 24.dp) },
    MochiTabItem(
        label = "Syllabus",
        selectedIcon = { tint -> SFIcon(SFIcons.BookFill, tint = tint, size = 24.dp) },
    ) { tint -> SFIcon(SFIcons.Book, tint = tint, size = 24.dp) },
)

/**
 * App root: theme (SF type, indigo accent, progressive top-bar blur), SF icons for Mochi's own glyphs, overscroll,
 * one MochiNavHost (root = tab scaffold; chapter and edit-order pages pushed on top), one toast host outside the nav
 * host so toasts survive page changes, and the confetti overlay drawn last.
 */
@Composable
fun NeetApp(quickAddRequests: Int) {
    // Flat iOS look: solid bars plus a progressive blur under the top bar, no liquid glass.
    // Sounds stay off; haptics use Mochi's adaptive defaults (O-Haptics on OPPO).
    CompositionLocalProvider(LocalMochiSoundSpec provides MochiSoundSpec.Off) {
        AppTheme(isDark = isSystemInDarkTheme()) {
            ProvideMochiIcons(SFIconProvider) {
            ProvideBackdrop {
                val nav = rememberMochiNavigator(Routes.ROOT)
                val tabs = rememberMochiTabScaffoldState()
                val toast = rememberMochiToastState()
                val confetti = remember { ConfettiState() }
                var subject by rememberSaveable { mutableIntStateOf(0) }
                // Quick-add requests from the widget: jump to Today first, then Today opens the inline row.
                val handled = rememberSaveable { mutableIntStateOf(0) }
                LaunchedEffect(quickAddRequests) {
                    if (quickAddRequests > handled.intValue) {
                        if (nav.canPop) nav.popTo(0)
                        tabs.select(0)
                    }
                }
                CompositionLocalProvider(LocalConfetti provides confetti) {
                ProvideMochiOverscroll {
                    MochiNavHost(nav, Modifier.fillMaxSize()) { route ->
                        when {
                            route == Routes.ROOT -> NeetPage {
                                MochiTabScaffold(
                                    items = AppTabs,
                                    state = tabs,
                                    background = LocalPageVeil.current,
                                    swipeBetweenTabs = false, // swipe rows and the grid own horizontal drags
                                    collapseOnScroll = false,
                                    behavior = MochiTabBarDefaults.behavior(),
                                    // iOS: the selected tab takes the accent.
                                    colors = MochiTabBarDefaults.colors(selectedContent = LocalAppColors.current.accent),
                                ) { index ->
                                    when (index) {
                                        0 -> TodayScreen(
                                            toast = toast,
                                            quickAddRequest = quickAddRequests,
                                            onQuickAddHandled = { handled.intValue = it },
                                            handledRequest = handled.intValue,
                                        )
                                        else -> SyllabusScreen(
                                            nav = nav,
                                            toast = toast,
                                            selected = subject,
                                            onSelect = { subject = it },
                                        )
                                    }
                                }
                            }
                            route.startsWith(Routes.CHAPTER) ->
                                ChapterScreen(chapterId = route.removePrefix(Routes.CHAPTER), toast = toast)
                            route.startsWith(Routes.ORDER) ->
                                EditOrderScreen(subject = Subject.valueOf(route.removePrefix(Routes.ORDER)))
                        }
                    }
                    MochiToastHost(toast)
                    val app = LocalAppColors.current
                    val ios = LocalIosPalette.current
                    val palette = remember(app, ios) {
                        listOf(app.accent, app.physics, app.chemistry, app.botany, app.zoology, ios.yellow, ios.teal)
                    }
                    // Last: above the bar and toasts, takes no touches.
                    ConfettiOverlay(confetti, palette)
                }
                }
            }
            }
        }
    }
}
