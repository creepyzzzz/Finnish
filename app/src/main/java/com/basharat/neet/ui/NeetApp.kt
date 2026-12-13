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
import com.basharat.neet.data.Subject
import com.basharat.neet.ui.common.Routes
import com.basharat.neet.ui.syllabus.ChapterScreen
import com.basharat.neet.ui.syllabus.EditOrderScreen
import com.basharat.neet.ui.syllabus.SyllabusScreen
import com.basharat.neet.ui.theme.NeetPage
import com.basharat.neet.ui.theme.ProvideBackdrop
import com.basharat.neet.ui.today.TodayScreen
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.haptic.MochiHapticSpec
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.ios.MochiIosTheme
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.MochiTabScaffold
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState
import ui.feice.mochi.sound.LocalMochiSoundSpec
import ui.feice.mochi.sound.MochiSoundSpec

private val AppTabs = persistentListOf(
    MochiTabItem(
        label = "Today",
        selectedIcon = { tint -> MochiLucideIcon("list-checks", tint = tint, style = MochiIconStyle.Filled) },
    ) { tint -> MochiLucideIcon("list-checks", tint = tint) },
    MochiTabItem(
        label = "Syllabus",
        selectedIcon = { tint -> MochiLucideIcon("book-open", tint = tint, style = MochiIconStyle.Filled) },
    ) { tint -> MochiLucideIcon("book-open", tint = tint) },
)

/**
 * App root: theme, the animated background clock, overscroll, one MochiNavHost (root = tab scaffold; chapter
 * and edit-order pages pushed on top), and one toast host outside the nav host so toasts survive page changes.
 * Every page draws its own animated background ([NeetPage]) so pushes stay opaque; they share one clock.
 */
@Composable
fun NeetApp(quickAddRequests: Int) {
    // Flat iOS look: solid bars plus the frosted scroll edge under the top bar, no liquid glass.
    // Sounds stay off; haptics use Mochi's adaptive defaults (O-Haptics on OPPO).
    CompositionLocalProvider(LocalMochiSoundSpec provides MochiSoundSpec.Off) {
        MochiIosTheme(
            isDark = isSystemInDarkTheme(),
            glass = false,
            blur = true,
            hapticSpec = MochiHapticSpec.Default,
        ) {
            ProvideBackdrop {
                val nav = rememberMochiNavigator(Routes.ROOT)
                val tabs = rememberMochiTabScaffoldState()
                val toast = rememberMochiToastState()
                var subject by rememberSaveable { mutableIntStateOf(0) }
                // Quick-add requests from the widget: jump to Today first, then Today opens the inline row.
                val handled = rememberSaveable { mutableIntStateOf(0) }
                LaunchedEffect(quickAddRequests) {
                    if (quickAddRequests > handled.intValue) {
                        if (nav.canPop) nav.popTo(0)
                        tabs.select(0)
                    }
                }
                ProvideMochiOverscroll {
                    MochiNavHost(nav, Modifier.fillMaxSize()) { route ->
                        when {
                            route == Routes.ROOT -> NeetPage {
                                MochiTabScaffold(
                                    items = AppTabs,
                                    state = tabs,
                                    background = Color.Transparent,
                                    swipeBetweenTabs = false, // swipe rows and the grid own horizontal drags
                                    collapseOnScroll = false,
                                    behavior = MochiTabBarDefaults.behavior(),
                                ) { index ->
                                    when (index) {
                                        0 -> TodayScreen(
                                            toast = toast,
                                            quickAddRequest = quickAddRequests,
                                            onQuickAddHandled = { handled.intValue = it },
                                            handledRequest = handled.intValue,
                                            onOpenSubject = { s ->
                                                subject = s.ordinal
                                                tabs.select(1)
                                            },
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
                }
            }
        }
    }
}
