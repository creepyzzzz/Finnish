package com.finnish.app

import ui.feice.mochi.theme.feedback
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.finnish.app.data.settings.ThemeMode
import com.finnish.app.ui.components.RoundCheck
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.theme.AppTheme
import com.finnish.app.ui.theme.LocalSettings
import com.kyant.capsule.ContinuousRoundedRectangle
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipDefaults
import ui.feice.mochi.basic.Text
import ui.feice.mochi.shape.MochiContinuity
import ui.feice.mochi.sound.LocalMochiSoundSpec
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.sound.MochiSoundSpec
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

/**
 * v0.14.0: the widget's +. A small sheet over the home screen, like Google Tasks: the home screen stays where it is
 * (blurred behind on Android 12+ when the phone allows window blur, dimmed otherwise), the sheet springs up from the
 * bottom with the keyboard already up, Return saves and closes, Today / Tomorrow chips choose the day. The app
 * itself never opens. Tap outside, back, or the x = close without saving.
 */
class QuickAddActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 31) {
            val wm = getSystemService(WindowManager::class.java)
            if (wm?.isCrossWindowBlurEnabled == true) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply { blurBehindRadius = (28 * resources.displayMetrics.density).toInt() }
            }
        }
        val graph = AppGraph.get(applicationContext)
        setContent {
            val settings = graph.settingsController.current
            val base = LocalDensity.current
            val density = remember(base, settings.size, settings.textScale, settings.fullSystemText) {
                Density(base.density * settings.size.factor, settings.fontScale(base.fontScale))
            }
            val dark = when (settings.theme) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            val sound = remember(settings.sounds, settings.soundsIgnorePhone) {
                if (settings.sounds) MochiSoundSpec(enabled = true, volumeScale = 0.85f, respectSystemSettings = !settings.soundsIgnorePhone) else MochiSoundSpec.Off
            }
            // v0.41.0: Compose's own haptics keep working under SystemHapticMute (installed below).
            val view = androidx.compose.ui.platform.LocalView.current
            val hostHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
            val haptic = remember(view, hostHaptic) { com.finnish.app.ui.components.UnmutedHapticFeedback(view, hostHaptic) }
            CompositionLocalProvider(
                LocalDensity provides density,
                LocalSettings provides settings,
                LocalMochiSoundSpec provides sound,
                androidx.compose.ui.platform.LocalHapticFeedback provides haptic,
            ) {
                AppTheme(isDark = dark, settings = settings) {
                    QuickAddSheet(
                        onSave = { title, day ->
                            // A process-wide scope: the activity finishes right after, the write must not be cancelled.
                            com.finnish.app.widget.TodayWidgetReceiver.scope.launch {
                                graph.tasks.add(title, day = day)
                                com.finnish.app.widget.WidgetRenderer.renderAll(applicationContext)
                            }
                        },
                        onDone = { finish(); overridePendingTransition(0, 0) },
                    )
                }
            }
        }
        // v0.41.0: mute Mochi 0.7.1's built-in system haptics (the app plays Mochi's old feedback itself).
        com.finnish.app.ui.components.SystemHapticMute.install(window)
    }
}

@Composable
private fun QuickAddSheet(onSave: (String, LocalDate) -> Unit, onDone: () -> Unit) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val settings = LocalSettings.current
    val feedback = MochiTheme.feedback
    val scope = rememberCoroutineScope()
    val rise = remember { Animatable(0f) }
    var text by remember { mutableStateOf("") }
    val today = remember { LocalDate.now() }
    var day by remember { mutableStateOf(today) }
    val focus = remember { FocusRequester() }
    val speed = settings.speed.factor
    val reduce = settings.reduceMotion

    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        if (reduce) rise.snapTo(1f) else rise.animateTo(1f, spring(0.82f, 420f * speed * speed))
    }

    fun close() {
        scope.launch {
            if (reduce) rise.snapTo(0f) else rise.animateTo(0f, spring(1f, 700f * speed * speed))
            onDone()
        }
    }

    fun save() {
        val clean = text.trim()
        if (clean.isEmpty()) {
            close()
            return
        }
        onSave(clean, day)
        feedback.perform(MochiSoundCue.Settle)
        text = ""
        scope.launch {
            delay(80)
            close()
        }
    }

    BackHandler { close() }
    val dark = cs.isDark
    val radius = settings.sheetRadius.dp
    val shape = remember(radius) { ContinuousRoundedRectangle(radius, radius, radius, radius, MochiContinuity) }
    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null) { close() },
        ) {
            drawRect(Color.Black, alpha = (if (dark) 0.42f else 0.22f) * rise.value.coerceIn(0f, 1f))
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(8.dp)
                .graphicsLayer {
                    val p = rise.value
                    translationY = (1f - p) * 220.dp.toPx()
                    alpha = p.coerceIn(0f, 1f)
                }
                .background(MochiDefaults.sheetBackground(), shape)
                .clickable(remember { MutableInteractionSource() }, indication = null) { }
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MochiBarIconButton(onClick = { close() }, modifier = Modifier.semantics { contentDescription = "Cancel" }) {
                    SFIcon(SFIcons.Xmark, size = 18.dp)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("New task", style = styles.navTitle, color = cs.onSurface, maxLines = 1)
                }
                MochiBarIconButton(
                    onClick = { save() },
                    enabled = text.isNotBlank(),
                    colors = MochiButtonDefaults.colors(MochiButtonStyle.Filled),
                    modifier = Modifier.semantics { contentDescription = "Add" },
                ) { SFIcon(SFIcons.Checkmark, size = 18.dp) }
            }
            Spacer(Modifier.heightIn(min = 8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(MochiDefaults.groupedContainer(), ContinuousRoundedRectangle(16.dp, 16.dp, 16.dp, 16.dp, MochiContinuity))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundCheck(checked = false, size = 22.dp)
                Spacer(Modifier.width(12.dp))
                BasicTextField(
                    value = text,
                    onValueChange = { v ->
                        if (v.contains('\n')) {
                            text = v.replace("\n", "")
                            save()
                        } else {
                            text = v.take(120)
                        }
                    },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    textStyle = styles.body.copy(color = cs.onSurface),
                    cursorBrush = SolidColor(cs.primary),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    decorationBox = { inner ->
                        Box {
                            if (text.isEmpty()) Text("New task", style = styles.body, color = cs.onSurfaceVariant, maxLines = 1)
                            inner()
                        }
                    },
                )
            }
            Spacer(Modifier.heightIn(min = 10.dp))
            Row(Modifier.padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(MochiChipDefaults.Spacing)) {
                MochiChip(label = "Today", selected = day == today, onClick = com.finnish.app.ui.components.chipClick { day = today })
                MochiChip(label = "Tomorrow", selected = day == today.plusDays(1), onClick = com.finnish.app.ui.components.chipClick { day = today.plusDays(1) })
            }
        }
    }
}
