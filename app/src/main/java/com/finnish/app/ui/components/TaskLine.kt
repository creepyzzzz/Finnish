package com.finnish.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.theme.MochiTheme

/** Where the divider under a [TaskLine] starts (at the title, like Mochi's own rows). */
fun taskLineDividerInset(leadingSize: Dp = MochiListDefaults.LeadingSize): Dp =
    MochiListDefaults.RowPadding + leadingSize + MochiListDefaults.LeadingGap

/**
 * A task row with Mochi's list geometry (padding, leading slot, gap, 52 dp minimum) whose title WRAPS up to three
 * lines (Mochi's MochiListRow keeps titles on one line, which truncated tasks at the owner's large font).
 * The whole row lights on press ([RowHighlight]).
 */
@Composable
fun TaskLine(
    title: String,
    done: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingSize: Dp = MochiListDefaults.LeadingSize,
    leading: @Composable () -> Unit,
    value: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** v0.42.0: a subtask title that Words Land can land on (same renderer as Mochi's Text). */
    titleSlot: WordsSlot? = null,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val highlight = MochiListDefaults.colors().highlight
    val press = remember { MutableInteractionSource() }
    val rows = com.finnish.app.ui.theme.LocalSettings.current.rows
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = rows.minHeight.dp)
            .clickable(interactionSource = press, indication = remember(highlight) { RowHighlight(highlight) }, onClick = onClick)
            .padding(start = MochiListDefaults.RowPadding, end = MochiListDefaults.RowPadding, top = rows.vPad.dp, bottom = rows.vPad.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(leadingSize), contentAlignment = Alignment.Center) { leading() }
        Spacer(Modifier.width(MochiListDefaults.LeadingGap))
        val titleColor = if (done) cs.onSurfaceVariant else cs.onSurface
        if (titleSlot != null) {
            WordsTitle(titleSlot, title, styles.body, titleColor, maxLines = 3, modifier = Modifier.weight(1f))
        } else {
            Text(
                text = title,
                style = styles.body,
                color = titleColor,
                maxLines = 3,
                modifier = Modifier.weight(1f),
            )
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(value, style = styles.body, color = cs.onSurfaceVariant, maxLines = 1)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/**
 * Full-row press highlight (iOS cell selection): a flat overlay in Mochi's row highlight colour. It waits 60 ms
 * (a finger that came to scroll never flashes the row), comes in fast and fades out slowly. Draw phase only.
 */
class RowHighlight(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, color)
    override fun equals(other: Any?): Boolean = other is RowHighlight && other.color == color
    override fun hashCode(): Int = color.hashCode()

    private class Node(private val source: InteractionSource, private val color: Color) :
        Modifier.Node(),
        DrawModifierNode,
        androidx.compose.ui.node.CompositionLocalConsumerModifierNode {
        private val alpha = Animatable(0f)
        private val path = androidx.compose.ui.graphics.Path()
        private var pathKey = 0L
        private var pathShape: androidx.compose.ui.graphics.Shape? = null

        override fun onAttach() {
            coroutineScope.launch {
                var job: kotlinx.coroutines.Job? = null
                source.interactions.collect { i ->
                    when (i) {
                        is PressInteraction.Press -> {
                            job?.cancel()
                            job = launch {
                                delay(60)
                                alpha.animateTo(1f, tween(70))
                            }
                        }
                        is PressInteraction.Release, is PressInteraction.Cancel -> {
                            // v0.15.0: a row that was lifted for a drag drops its highlight at once (no grey fade).
                            if (currentValueOf(LocalRowLift)?.lifted?.invoke() == true) {
                                job?.cancel()
                                alpha.snapTo(0f)
                                return@collect
                            }
                            val shown = alpha.value > 0f || job?.isActive == true
                            job?.cancel()
                            job = launch {
                                // A quick tap still shows a short flash, like iOS.
                                if (shown && alpha.value < 0.6f && i is PressInteraction.Release) alpha.animateTo(1f, tween(60))
                                alpha.animateTo(0f, tween(320))
                            }
                        }
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            // v0.15.0: never grey while the row is lifted for a drag (the long press had lit it).
            val lifted = currentValueOf(LocalRowLift)?.lifted?.invoke() == true
            val a = if (lifted) 0f else alpha.value
            if (a > 0f) drawHighlight(a)
            drawContent()
        }

        /**
         * v0.11.0: the highlight takes the shape of the card it sits in (first row = card's top corners, last row =
         * bottom corners), so it never spills square past the rounded card. Outside a card it stays a plain rect.
         */
        private fun ContentDrawScope.drawHighlight(a: Float) {
            val card = currentValueOf(LocalCardClip)
            val cardCoords = card?.coords
            val me = if (isAttached) requireLayoutCoordinates() else null
            if (card == null || cardCoords == null || me == null || !cardCoords.isAttached || !me.isAttached ||
                card.shape === androidx.compose.ui.graphics.RectangleShape
            ) {
                drawRect(color, alpha = a)
                return
            }
            val off = cardCoords.localPositionOf(me, androidx.compose.ui.geometry.Offset.Zero)
            val cw = cardCoords.size.width
            val ch = cardCoords.size.height
            val key = (cw.toLong() shl 32) or ch.toLong()
            if (key != pathKey || pathShape !== card.shape) {
                pathKey = key
                pathShape = card.shape
                path.reset()
                path.addOutline(card.shape.createOutline(androidx.compose.ui.geometry.Size(cw.toFloat(), ch.toFloat()), layoutDirection, this))
            }
            translate(-off.x, -off.y) {
                clipPath(path) {
                    // v0.12.0: a first / last row reaches the card's edge (the card's own top / bottom padding), so no
                    // white sliver shows between the highlight and the rounded corners.
                    val reach = 14.dp.toPx()
                    val top = if (off.y < reach) 0f else off.y
                    val bottom = if (ch - (off.y + size.height) < reach) ch.toFloat() else off.y + size.height
                    drawRect(color, topLeft = androidx.compose.ui.geometry.Offset(off.x, top), size = androidx.compose.ui.geometry.Size(size.width, bottom - top), alpha = a)
                }
            }
        }
    }
}
