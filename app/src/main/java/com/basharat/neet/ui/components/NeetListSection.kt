@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

// Adapted from Mochi Compose's MochiLazyListSection.kt / MochiList.kt (Apache-2.0, (c) mochi-compose contributors):
// the same grouped cards, but the corner radius follows the app's "Cards" corner setting instead of Mochi's fixed 26 dp.

package com.basharat.neet.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.basharat.neet.ui.theme.LocalSettings
import com.kyant.capsule.ContinuousRoundedRectangle
import ui.feice.mochi.list.ListCardImpl
import ui.feice.mochi.list.LocalMochiListItemSpacing
import ui.feice.mochi.list.MochiListColors
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListSectionFooter
import ui.feice.mochi.list.MochiListSectionHeader
import ui.feice.mochi.list.MochiListSectionScope
import ui.feice.mochi.list.SectionRowType
import ui.feice.mochi.list.SectionSegmentLink
import ui.feice.mochi.shape.MochiContinuity

/**
 * The card a row sits in (v0.11.0), so a press highlight can take the card's shape: the first row gets the card's top
 * corners, the last its bottom corners, and nothing spills past the rounded edge. Plain holder (no state): the
 * highlight reads it in the draw phase only.
 */
@androidx.compose.runtime.Stable
class CardClip {
    var shape: Shape = RectangleShape
    var coords: androidx.compose.ui.layout.LayoutCoordinates? = null
}

val LocalCardClip = androidx.compose.runtime.staticCompositionLocalOf<CardClip?> { null }

/**
 * v0.15.0: lets a row inside a lazy card segment fade that segment's dividers out while one of its rows is lifted
 * for a drag (Mochi: `showDividers = !state.isDragging`), so no hairline crosses the lifted row.
 */
@androidx.compose.runtime.Stable
class SegmentDividers {
    var hidden by androidx.compose.runtime.mutableStateOf(false)
}

val LocalSegmentDividers = androidx.compose.runtime.staticCompositionLocalOf<SegmentDividers?> { null }

/** The card corner from Settings > Shapes > Cards (8..32 dp; 22 by default). Every grouped card reads this. */
@Composable
@ReadOnlyComposable
fun cardCorner(): Dp = LocalSettings.current.cardRadius.dp

private class CornerShapes(r: Dp) {
    val both: Shape = ContinuousRoundedRectangle(r, r, r, r, MochiContinuity)
    val top: Shape = ContinuousRoundedRectangle(r, r, 0.dp, 0.dp, MochiContinuity)
    val bottom: Shape = ContinuousRoundedRectangle(0.dp, 0.dp, r, r, MochiContinuity)
}

private val shapeCache = HashMap<Int, CornerShapes>()

private fun shapesFor(r: Dp): CornerShapes = shapeCache.getOrPut((r.value * 10).toInt()) { CornerShapes(r) }

/** Card shape with the settings corner on all four sides (non-lazy cards, previews, the pinned header). */
@Composable
@ReadOnlyComposable
fun cardShape(): Shape = shapesFor(cardCorner()).both

/** Drop-in for Mochi's `mochiListSection`, with the corner from settings. */
fun LazyListScope.neetListSection(
    key: Any,
    header: String? = null,
    footer: String? = null,
    colors: MochiListColors? = null,
    /**
     * v0.16.0: long-press drag-to-reorder of this section's rows (Today's tasks), on the same RowReorder model as
     * subtasks. The row keys given to `rows(key = ...)` are the reorder keys; indexes are section positions.
     */
    reorder: SectionReorder? = null,
    /** v0.22.0: an extra modifier on every slice of the card (the day-turn arrival); null = none. */
    arrive: (@Composable () -> Modifier)? = null,
    content: MochiListSectionScope.() -> Unit,
) {
    val rows = Rows().apply(content)
    val total = rows.total
    if (total == 0) {
        if (header != null || footer != null) {
            item(key = "mochi-section:$key") {
                val c = colors ?: MochiListDefaults.colors()
                Column(Modifier.fillMaxWidth()) {
                    // v0.13.0: headers fade (and blur) as they pass under the top bar, never sitting beside the small title.
        if (header != null) Box(Modifier.fillMaxWidth().barFade().barBlur()) { MochiListSectionHeader(header, color = c.secondary) }
                    if (footer != null) Box(Modifier.fillMaxWidth().barFade().barBlur()) { MochiListSectionFooter(footer, color = c.secondary) }
                }
            }
        }
        return
    }
    rows.intervals.forEach { iv ->
        items(
            count = iv.count,
            key = { i -> sectionKey(key, iv.key?.invoke(i)?.toString() ?: "#${iv.start + i}") },
            contentType = { i -> SectionRowType(iv.contentType(i)) },
        ) { i ->
            val index = iv.start + i
            Segment(
                key, index, index == 0, index == total - 1, header.takeIf { index == 0 }, footer.takeIf { index == total - 1 }, colors,
                reorder = reorder, rowKey = iv.key?.invoke(i), lastIndex = total - 1, arrive = arrive,
            ) {
                iv.content(i)
            }
        }
    }
}

/** The lazy key of a row in a [neetListSection] (v0.14.0: shared with drag-to-reorder). */
fun sectionKey(section: Any, row: String): String = "mochi-section:$section:$row"

/** Drop-in for Mochi's `MochiListCard` with the settings corner. */
@Composable
fun NeetListCard(
    modifier: Modifier = Modifier,
    colors: MochiListColors = MochiListDefaults.colors(),
    showDividers: Boolean = true,
    animateHeight: Boolean = true,
    content: @Composable () -> Unit,
) {
    val clip = remember { CardClip() }
    clip.shape = cardShape()
    ListCardImpl(
        colors,
        showDividers,
        animateHeight,
        clip.shape,
        modifier.onPlaced { clip.coords = it },
        content = { androidx.compose.runtime.CompositionLocalProvider(LocalCardClip provides clip, content = content) },
    )
}

/** Drop-in for Mochi's `MochiListSection` with the settings corner. */
@Composable
fun NeetListSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    colors: MochiListColors = MochiListDefaults.colors(),
    animateHeight: Boolean = true,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (header != null) MochiListSectionHeader(header, color = colors.secondary)
        NeetListCard(colors = colors, animateHeight = animateHeight, content = content)
        if (footer != null) MochiListSectionFooter(footer, color = colors.secondary)
    }
}

private class Interval(
    val start: Int,
    val count: Int,
    val key: ((Int) -> Any)?,
    val contentType: (Int) -> Any?,
    val content: @Composable (Int) -> Unit,
)

private class Rows : MochiListSectionScope {
    val intervals = ArrayList<Interval>()
    var total = 0

    override fun row(key: Any?, contentType: Any?, content: @Composable () -> Unit) {
        rows(1, if (key != null) { _ -> key } else null, { contentType }) { content() }
    }

    override fun rows(count: Int, key: ((Int) -> Any)?, contentType: (Int) -> Any?, content: @Composable (Int) -> Unit) {
        if (count <= 0) return
        intervals += Interval(total, count, key, contentType, content)
        total += count
    }
}

@Composable
private fun Segment(
    section: Any,
    index: Int,
    first: Boolean,
    last: Boolean,
    header: String?,
    footer: String?,
    colors: MochiListColors?,
    reorder: SectionReorder? = null,
    rowKey: Any? = null,
    lastIndex: Int = 0,
    arrive: (@Composable () -> Modifier)? = null,
    content: @Composable () -> Unit,
) {
    val c = colors ?: MochiListDefaults.colors()
    val arriveModifier = arrive?.invoke() ?: Modifier
    val shapes = shapesFor(cardCorner())
    val shape = when {
        first && last -> shapes.both
        first -> shapes.top
        last -> shapes.bottom
        else -> RectangleShape
    }
    val spacing = if (last) 0.dp else LocalMochiListItemSpacing.current
    val link = if (first && last) {
        null
    } else {
        remember(section, index) { SectionSegmentLink(section, index, !last) }.also {
            it.hasNext = !last
            DisposableEffect(it) { onDispose { it.release() } }
        }
    }
    val clip = remember { CardClip() }
    clip.shape = shape
    val dividers = remember { SegmentDividers() }
    val r = reorder?.takeIf { rowKey != null }
    // v0.16.0: the reorder node sits just inside the slice's spacing cut (so it measures the whole visible slice,
    // spacing included) and outside the card, so the slice (card colour, row, dividers) lifts and glides whole; the
    // lazy item root takes the draw order (lifted row on top).
    val reorderModifier = if (r != null) {
        val rowCard = remember(shape, r.corner, lastIndex) { RowCard(shape, r.corner, lastIndex) }
        Modifier.rowReorder(r.state, rowKey!!, index, r.color, r.liftShape, r.enabled, rowCard)
    } else {
        Modifier
    }
    val cardModifier = (if (last) Modifier else Modifier.coverSpacing(spacing)).then(reorderModifier).onPlaced { clip.coords = it }
    val dragging = r?.state?.isDragging == true
    Column(Modifier.fillMaxWidth().then(if (r != null) Modifier.rowReorderZ(r.state, rowKey!!) else Modifier).then(arriveModifier)) {
        // v0.13.0: headers fade (and blur) as they pass under the top bar, never sitting beside the small title.
        if (header != null) Box(Modifier.fillMaxWidth().barFade().barBlur()) { MochiListSectionHeader(header, color = c.secondary) }
        ListCardImpl(
            modifier = cardModifier,
            colors = c,
            showDividers = !dividers.hidden && !dragging,
            animateHeight = false,
            shape = shape,
            topEdge = first,
            bottomEdge = last,
            // Constant until a drag first hides them (then Mochi fades them in 160 ms).
            staticDividers = false,
            link = link,
            content = {
                androidx.compose.runtime.CompositionLocalProvider(LocalCardClip provides clip, LocalSegmentDividers provides dividers, content = content)
            },
        )
        if (footer != null) Box(Modifier.fillMaxWidth().barFade().barBlur()) { MochiListSectionFooter(footer, color = c.secondary) }
    }
}

private fun Modifier.coverSpacing(spacing: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val spacingPx = spacing.roundToPx().coerceAtLeast(0)
    val cut = spacingPx.coerceAtMost(p.height)
    val shiftDown = (spacingPx - p.height).coerceAtLeast(0)
    layout(p.width, p.height - cut) { p.place(0, shiftDown) }
}
